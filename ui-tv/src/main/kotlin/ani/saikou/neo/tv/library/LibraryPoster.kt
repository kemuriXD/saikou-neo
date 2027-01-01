package ani.saikou.neo.tv.library

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.preferred
import ani.saikou.neo.shared.library.LibraryShow
import ani.saikou.neo.shared.library.ScoreFormat
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.focusLift
import ani.saikou.neo.tv.ui.placeholder
import ani.saikou.neo.tv.ui.rememberPulse
import coil3.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date

/** A poster on one of your lists: how many new episodes are waiting in its corner, and the one to watch next under its title. */
@Composable
internal fun LibraryPoster(
    show: LibraryShow,
    scoreFormat: ScoreFormat,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val dimensions = NeoTheme.dimensions
    val shape = RoundedCornerShape(dimensions.radiusCard)
    var focused by remember { mutableStateOf(false) }
    var loading by remember(show.coverImageUrl) { mutableStateOf(show.coverImageUrl != null) }
    Column(Modifier.width(dimensions.cardPosterWidth), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Card(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier.size(dimensions.cardPosterWidth, dimensions.cardPosterHeight).onFocusChanged { focused = it.isFocused },
            shape = CardDefaults.shape(shape),
            scale = CardDefaults.scale(focusedScale = dimensions.focusScale),
            border = CardDefaults.border(focusedBorder = Border(BorderStroke(dimensions.focusRing, colors.focusFill), shape = shape)),
            glow = CardDefaults.glow(focusedGlow = focusLift()),
        ) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = show.coverImageUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    onSuccess = { loading = false },
                    onError = { loading = false },
                    modifier = Modifier.fillMaxSize().placeholder(colors.bgHigh, RectangleShape, rememberPulse(loading)),
                )
                if (show.newEpisode) {
                    Text(
                        pluralStringResource(R.plurals.library_new, show.newEpisodes, show.newEpisodes),
                        style = typography.captionStrong.copy(fontSize = 14.sp),
                        color = colors.textPrimary,
                        maxLines = 1,
                        modifier =
                            Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                                .background(colors.bgBase, RoundedCornerShape(7.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
        Column {
            Text(
                show.title.preferred().orEmpty(),
                style = typography.label,
                color = if (focused) colors.textPrimary else colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                caption(show, scoreFormat).orEmpty(),
                style = typography.caption,
                color = colors.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The episode to watch next, when it airs once you've seen them all, or your score for a show you've finished. */
@Composable
private fun caption(
    show: LibraryShow,
    scoreFormat: ScoreFormat,
): String? {
    val upcoming = show.nextEpisode
    val airsAt = show.nextAiringAt
    val total = show.episodes
    val next = show.progress + 1
    return when {
        upcoming != null && airsAt != null && next >= upcoming -> {
            val day = SimpleDateFormat("EEEE", LocalLocale.current.platformLocale).format(Date(airsAt * 1000))
            stringResource(R.string.library_episode_airs, upcoming, day)
        }

        total != null && next > total -> {
            scoreFormat.show(show.score)?.let { stringResource(R.string.library_score, it) }
                ?: pluralStringResource(R.plurals.library_total, total, total)
        }

        total != null -> {
            stringResource(R.string.library_episode_of, next, total)
        }

        else -> {
            stringResource(R.string.library_episode, next)
        }
    }
}
