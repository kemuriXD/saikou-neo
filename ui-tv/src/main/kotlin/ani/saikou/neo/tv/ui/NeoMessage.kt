package ani.saikou.neo.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.tv.theme.NeoTheme

private val MessageWidth = 440.dp
private val MessageTile = 56.dp
private val MessageIcon = 28.dp
private val TileShape = RoundedCornerShape(18.dp)
private val LineGap = 12.dp
private val ActionsGap = 24.dp
private val NoteHeight = 34.dp

/**
 * What a screen says in place of its shows when it has none: an [icon], a [title], what to do about it in [body] and the
 * buttons for that. A [note] says what happens by itself, in a pill with [noteIcon], or what to take care over, with no icon.
 */
@Composable
internal fun NeoMessage(
    icon: ImageVector,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    tint: Color = NeoTheme.colors.textPrimary,
    note: String? = null,
    noteIcon: ImageVector? = NeoIcons.Reset,
    actions: @Composable RowScope.() -> Unit,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    Column(modifier.width(MessageWidth), verticalArrangement = Arrangement.spacedBy(LineGap)) {
        Box(Modifier.size(MessageTile).background(colors.glassMid, TileShape), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(MessageIcon))
        }
        Text(title, style = typography.headline, color = colors.textPrimary)
        Text(body, style = typography.body.copy(fontSize = 19.sp, lineHeight = 26.sp), color = colors.textSecondary)
        NeoButtonRow(Modifier.padding(top = ActionsGap - LineGap), content = actions)
        if (note != null && noteIcon == null) Text(note, style = typography.caption, color = colors.textTertiary)
        if (note != null && noteIcon != null) {
            Row(
                Modifier.height(NoteHeight).background(colors.glassLow, CircleShape).padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(noteIcon, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(15.dp))
                Text(note, style = typography.label, color = colors.textSecondary)
            }
        }
    }
}
