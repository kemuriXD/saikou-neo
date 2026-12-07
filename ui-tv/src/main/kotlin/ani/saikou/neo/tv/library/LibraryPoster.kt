package ani.saikou.neo.tv.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.preferred
import ani.saikou.neo.shared.library.LibraryShow
import ani.saikou.neo.shared.library.ScoreFormat
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.placeholder
import ani.saikou.neo.tv.ui.rememberPulse
import coil3.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date

/** A poster on one of your lists: your progress in a badge, a pink New when an episode is waiting, and what's next under the title. */
@Composable
internal fun LibraryPoster(
    show: LibraryShow,
    scoreFormat: ScoreFormat,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    val shape = RoundedCornerShape(dimensions.radiusMd)
    var focused by remember { mutableStateOf(false) }
    var loading by remember(show.coverImageUrl) { mutableStateOf(show.coverImageUrl != null) }
    Column(Modifier.width(112.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier.size(112.dp, 168.dp).onFocusChanged { focused = it.isFocused },
            shape = CardDefaults.shape(shape),
            scale = CardDefaults.scale(focusedScale = dimensions.focusScale),
            border = CardDefaults.border(focusedBorder = Border(BorderStroke(dimensions.focusRing, colors.focus), shape = shape)),
            glow = CardDefaults.glow(focusedGlow = Glow(Color.White.copy(alpha = 0.28f), dimensions.glowFocus)),
        ) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = show.coverImageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    onSuccess = { loading = false },
                    onError = { loading = false },
                    modifier = Modifier.fillMaxSize().placeholder(colors.surfaceRaised, RectangleShape, rememberPulse(loading)),
                )
                Badge(
                    progressText(show),
                    background = colors.ink.copy(alpha = 0.85f),
                    color = colors.paper,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                )
                if (show.newEpisode) {
                    Badge(
                        stringResource(R.string.library_new),
                        background = colors.pink,
                        color = colors.ink,
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
                    )
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                show.title.preferred().orEmpty(),
                style = NeoTheme.typography.label.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold),
                color = if (focused) colors.paper else colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                caption(show, scoreFormat).orEmpty(),
                style = NeoTheme.typography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = colors.textFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun Badge(
    text: String,
    background: Color,
    color: Color,
    modifier: Modifier,
) {
    Text(
        text,
        style = NeoTheme.typography.label.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold),
        color = color,
        maxLines = 1,
        modifier = modifier.background(background, CircleShape).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
private fun progressText(show: LibraryShow): String =
    show.episodes?.let { stringResource(R.string.library_progress, show.progress, it) } ?: show.progress.toString()

/** What's next for the show: an episode waiting, when the next one airs, how many are left, or your score. */
@Composable
private fun caption(
    show: LibraryShow,
    scoreFormat: ScoreFormat,
): String? {
    val nextEpisode = show.nextEpisode
    val airsAt = show.nextAiringAt
    val left = show.episodesLeft
    return when {
        show.newEpisode -> {
            stringResource(R.string.library_episode_out, "E${show.progress + 1}")
        }

        nextEpisode != null && airsAt != null -> {
            stringResource(
                R.string.library_episode_airs,
                nextEpisode,
                SimpleDateFormat("EEEE", LocalLocale.current.platformLocale).format(
                    Date(airsAt * 1000),
                ),
            )
        }

        left != null -> {
            pluralStringResource(R.plurals.library_left, left, left)
        }

        else -> {
            scoreFormat.show(show.score)?.let { stringResource(R.string.library_score, it) }
        }
    }
}
