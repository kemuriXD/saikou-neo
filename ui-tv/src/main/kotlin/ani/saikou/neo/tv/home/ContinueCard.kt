package ani.saikou.neo.tv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.art
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.placeholder
import ani.saikou.neo.tv.ui.rememberPulse
import coil3.compose.AsyncImage

private val Inset = 12.dp
private val ProgressHeight = 4.dp

// The title and time left sit 5 dp above the progress line.
private val TextBottom = Inset + ProgressHeight + 5.dp

/** What a [ContinueCard] shows: the episode's still, or the show's art for one from your AniList list, which has none. */
internal fun continueArt(
    card: AnimeCard,
    progress: WatchProgress,
): String? = progress.still ?: card.art

/** A show to carry on with: the episode's still, the title, the episode and time left, and how far in it is. */
@Composable
internal fun ContinueCard(
    card: AnimeCard,
    progress: WatchProgress,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    // The card pulses until its art is in, or until it can't come.
    val art = continueArt(card, progress)
    var loading by remember(art) { mutableStateOf(art != null) }
    WideCard(onClick, modifier) {
        Box(Modifier.fillMaxSize().placeholder(colors.bgHigh, RectangleShape, rememberPulse(loading))) {
            AsyncImage(
                model = art,
                onSuccess = { loading = false },
                onError = { loading = false },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color.Transparent, colors.bgBase.copy(alpha = 0.5f), colors.bgBase.copy(alpha = 0.94f))),
                ),
            )
            Column(Modifier.align(Alignment.BottomStart).padding(start = Inset, end = Inset, bottom = TextBottom)) {
                Text(
                    text = card.displayTitle(),
                    style = NeoTheme.typography.label,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.home_continue_meta, progress.episode, progress.minutesLeft),
                    style = NeoTheme.typography.caption,
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
            // Inset and round at both ends, so it doesn't run into the card's rounded corners.
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(Inset)
                    .fillMaxWidth()
                    .height(ProgressHeight)
                    .background(colors.glassHigh, CircleShape),
            ) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress.fraction).background(colors.accentFill, CircleShape))
            }
        }
    }
}
