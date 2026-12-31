package ani.saikou.neo.phone

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneColors
import ani.saikou.neo.phone.theme.PhoneDimensions

/** A card on glass: a message, a TV with nothing around it, a build to install. [outlined] adds the hairline edge. */
@Composable
internal fun PhoneCard(
    modifier: Modifier = Modifier,
    outlined: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(PhoneDimensions.radiusCard)
    Column(
        modifier
            .fillMaxWidth()
            .background(PhoneColors.glassLow, shape)
            .then(if (outlined) Modifier.border(1.dp, PhoneColors.lineSoft, shape) else Modifier)
            .padding(PhoneDimensions.space4),
        verticalArrangement = Arrangement.spacedBy(PhoneDimensions.space3),
        content = content,
    )
}

/** The heading over a [PhoneGroup]. */
@Composable
internal fun GroupTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.fillMaxWidth().padding(horizontal = PhoneDimensions.space2).semantics { heading() },
    )
}

/** A [PhoneGroup] under its [title]. */
@Composable
internal fun TitledGroup(
    title: String,
    modifier: Modifier = Modifier,
    icons: Boolean = false,
    rows: @Composable () -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(PhoneDimensions.space3)) {
        GroupTitle(title)
        PhoneGroup(icons = icons, rows = rows)
    }
}

/** Rows on one card, with a hairline between each. Rows with an icon start the line under their words. */
@Composable
internal fun PhoneGroup(
    modifier: Modifier = Modifier,
    icons: Boolean = false,
    rows: @Composable () -> Unit,
) {
    // The top of each row after the first, found as they're laid out and only read to draw the lines.
    var edges by remember { mutableStateOf(emptyList<Int>()) }
    val inset = if (icons) ICON_ROW_TEXT else PhoneDimensions.space4
    Layout(
        content = rows,
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(PhoneDimensions.radiusCard))
                .background(PhoneColors.glassLow)
                .drawWithContent {
                    drawContent()
                    edges.forEach { y ->
                        drawLine(
                            PhoneColors.lineSoft,
                            Offset(inset.toPx(), y.toFloat()),
                            Offset(size.width - PhoneDimensions.space4.toPx(), y.toFloat()),
                            1.dp.toPx(),
                        )
                    }
                },
    ) { measurables, constraints ->
        val placed = measurables.map { it.measure(constraints.copy(minHeight = 0)) }
        val tops = placed.runningFold(0) { y, row -> y + row.height }
        edges = tops.drop(1).dropLast(1)
        layout(constraints.maxWidth, tops.last()) {
            placed.forEachIndexed { index, row -> row.placeRelative(0, tops[index]) }
        }
    }
}

/**
 * The design's list row: an [icon] on a tile, a [title], a line of [help] and what's at its [end], such as a chevron, a
 * switch or a tick. Put what a press does on [modifier].
 */
@Composable
internal fun PhoneRow(
    title: String,
    modifier: Modifier = Modifier,
    help: String? = null,
    helpColor: Color = PhoneColors.textTertiary,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    end: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = PhoneDimensions.space4, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { IconTile(it) }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = if (enabled) PhoneColors.textPrimary else PhoneColors.textTertiary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            help?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = helpColor) }
        }
        end?.invoke()
    }
}

/** An icon on its glass tile, at the start of a row. */
@Composable
internal fun IconTile(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier.size(38.dp).background(PhoneColors.glassMid, RoundedCornerShape(PhoneDimensions.radiusMd)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp), tint = PhoneColors.textPrimary)
    }
}

/** What a row ends with when it opens a page, or the browser. */
@Composable
internal fun RowEnd(
    @DrawableRes icon: Int,
) {
    Icon(painterResource(icon), contentDescription = null, Modifier.size(18.dp), tint = PhoneColors.textTertiary)
}

/** The tick on the picked one of several rows. The others keep its space, so their words don't move. */
@Composable
internal fun RowTick(picked: Boolean) {
    Box(Modifier.size(20.dp)) {
        if (picked) Icon(painterResource(R.drawable.icon_check), contentDescription = null, tint = PhoneColors.accentText)
    }
}

/** Where a row's words start when it has an icon: the margin, the tile and the gap after it. */
private val ICON_ROW_TEXT = 68.dp

/** Something that needs you, or didn't work: its [title], what to do, and its buttons. */
@Composable
internal fun MessageCard(
    title: String,
    body: String,
    @DrawableRes icon: Int? = null,
    buttons: @Composable RowScope.() -> Unit,
) {
    PhoneCard {
        Row(horizontalArrangement = Arrangement.spacedBy(PhoneDimensions.space3), verticalAlignment = Alignment.CenterVertically) {
            icon?.let { IconTile(it) }
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
        }
        Text(body, style = MaterialTheme.typography.bodyMedium, color = PhoneColors.textSecondary)
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(PhoneDimensions.space2, Alignment.End),
            verticalArrangement = Arrangement.spacedBy(PhoneDimensions.space2),
        ) { buttons() }
    }
}
