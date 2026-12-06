package ani.saikou.neo.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme

internal const val SAVED_SIGN_TAG = "saved-sign"

/**
 * A sign at the top of a screen, such as "Private mode · AniList isn't updated": [icon], [title] and a muted [detail].
 * It never takes focus.
 */
@Composable
internal fun StatusSign(
    icon: ImageVector,
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier
            .background(colors.surfaceScrim, shape)
            .border(1.dp, colors.outline, shape)
            .padding(start = 12.dp, end = 14.dp, top = 7.dp, bottom = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = colors.paper, modifier = Modifier.size(16.dp))
        val style = NeoTheme.typography.caption.copy(fontSize = 13.sp)
        Text(title, style = style.copy(fontWeight = FontWeight.SemiBold), color = colors.paper)
        Text(detail, style = style, color = colors.textMuted)
    }
}

/**
 * "Backup copy · AniList isn't answering", on Home and Details while they show what AniList last sent (#319) or the backup
 * copy of its catalogue (#670).
 */
@Composable
internal fun SavedSign(modifier: Modifier = Modifier) {
    StatusSign(
        NeoIcons.Info,
        stringResource(R.string.saved_copy),
        stringResource(R.string.saved_copy_detail),
        modifier.testTag(SAVED_SIGN_TAG),
    )
}
