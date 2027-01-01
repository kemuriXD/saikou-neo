package ani.saikou.neo.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.tv.theme.NeoTheme

// From the design's Components page: a side panel floats 16 dp in from the right, and as tall as what's in it.
internal val PanelWidth = 372.dp
private val PanelInsetX = 16.dp
private val PanelInsetY = 19.dp
private val PanelGap = 6.dp

/** Between the rows of a panel with so many that they only just fit on the screen. */
internal val TightPanelGap = 4.dp
private val PanelPadding = 18.dp
private val PanelPaddingTop = 22.dp
private val PanelHeadingPadding = 14.dp

// On top of the gap between a panel's rows.
private val DividerRoom = 6.dp

// The screen is darkest on the left, where the panel leaves it showing.
private const val DIM_START = 0.9f
private const val DIM_MIDDLE = 0.6f
private const val DIM_END = 0.35f

private val DialogWidth = 460.dp
private val DialogPadding = 32.dp
private val DialogPaddingBottom = 28.dp
private val DialogGap = 10.dp
private val TileSize = 48.dp
private val TileIcon = 24.dp

/** The dimmed screen behind a [NeoPanel]. */
@Composable
internal fun PanelDim() {
    CoversScreen()
    val base = NeoTheme.colors.bgBase
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(listOf(base.copy(alpha = DIM_START), base.copy(alpha = DIM_MIDDLE), base.copy(alpha = DIM_END))),
            ),
    )
}

/** The rounded box a panel or a menu sits in, nearly solid as the Fire TV can't blur what's behind it. */
@Composable
internal fun Modifier.panelSurface(
    fill: Color = NeoTheme.colors.panel,
    corner: Dp = NeoTheme.dimensions.radiusPanel,
): Modifier {
    val shape = RoundedCornerShape(corner)
    return background(fill, shape).border(1.dp, NeoTheme.colors.lineSoft, shape)
}

/** A side panel over [PanelDim]. Start it with a [PanelHeading], then rows such as [NeoOptionRow] [gap] apart. */
@Composable
internal fun BoxScope.NeoPanel(
    modifier: Modifier = Modifier,
    gap: Dp = PanelGap,
    width: Dp = PanelWidth,
    content: @Composable ColumnScope.() -> Unit,
) = Column(
    Modifier
        .align(Alignment.CenterEnd)
        .padding(horizontal = PanelInsetX, vertical = PanelInsetY)
        .width(width)
        .then(modifier)
        .panelSurface()
        .padding(start = PanelPadding, top = PanelPaddingTop, end = PanelPadding, bottom = PanelPadding),
    verticalArrangement = Arrangement.spacedBy(gap),
    content = content,
)

/** A panel's [title] with a line under it. [eyebrow] goes over it, such as the show it's about, and [body] after it. */
@Composable
internal fun PanelHeading(
    title: String,
    body: String? = null,
    eyebrow: String? = null,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    Column {
        Column(
            Modifier.padding(start = PanelHeadingPadding, end = PanelHeadingPadding, bottom = PanelGap),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            eyebrow?.let {
                Text(it, style = typography.captionStrong, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // A title can carry a name from another device, so it never runs past two lines.
            Text(title, style = typography.panelTitle, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            body?.let { Text(it, style = typography.caption, color = colors.textSecondary) }
        }
        PanelDivider()
    }
}

/** The line under a panel's heading and between its groups of rows, with room above and below it. */
@Composable
internal fun PanelDivider() = ThinLine(Modifier.padding(vertical = DividerRoom))

/** Only the line, for rows that carry their own room. */
@Composable
internal fun ThinLine(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().height(1.dp).background(NeoTheme.colors.glassHigh))

/**
 * A dialog in the middle of the dimmed screen: an [icon] in a tile, a [title], a line on what happens, then its
 * choices from [content], usually in [NeoDialogButtons] or [NeoConfirmButtons]. [modifier] goes on the box itself.
 */
@Composable
internal fun BoxScope.NeoDialog(
    title: String,
    modifier: Modifier = Modifier,
    body: String? = null,
    icon: ImageVector? = null,
    iconTint: Color = Color.Unspecified,
    width: Dp = DialogWidth,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = NeoTheme.colors
    CoversScreen()
    Box(Modifier.fillMaxSize().background(colors.scrim))
    Column(
        Modifier
            .align(Alignment.Center)
            .width(width)
            .then(modifier)
            .semantics { paneTitle = title }
            .panelSurface(colors.dialog)
            .padding(start = DialogPadding, top = DialogPadding, end = DialogPadding, bottom = DialogPaddingBottom),
        verticalArrangement = Arrangement.spacedBy(DialogGap),
    ) {
        icon?.let { IconTile(it, iconTint.takeOrElse { colors.textPrimary }) }
        Text(title, style = NeoTheme.typography.panelTitle, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        body?.let { Text(it, style = NeoTheme.typography.bodyLarge, color = colors.textSecondary) }
        content()
    }
}

/** An icon in a rounded tile, over a dialog's title or a message. */
@Composable
internal fun IconTile(
    icon: ImageVector,
    tint: Color = NeoTheme.colors.textPrimary,
) = Box(
    Modifier.size(TileSize).background(NeoTheme.colors.glassMid, RoundedCornerShape(NeoTheme.dimensions.radiusLg)),
    contentAlignment = Alignment.Center,
) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(TileIcon)) }
