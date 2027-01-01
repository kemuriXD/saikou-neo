package ani.saikou.neo.tv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.catalogue.EpisodeKind
import ani.saikou.neo.shared.details.EpisodeLine
import ani.saikou.neo.shared.details.EpisodeList
import ani.saikou.neo.shared.details.EpisodeMark
import ani.saikou.neo.shared.details.episodeRanges
import ani.saikou.neo.shared.details.lineFor
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.details.ThumbOverlay
import ani.saikou.neo.tv.details.WatchedLine
import ani.saikou.neo.tv.details.duration
import ani.saikou.neo.tv.details.meta
import ani.saikou.neo.tv.details.thumb
import ani.saikou.neo.tv.home.displayTitle
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoPanel
import ani.saikou.neo.tv.ui.NeoPill
import ani.saikou.neo.tv.ui.NeoRow
import ani.saikou.neo.tv.ui.PanelDim
import ani.saikou.neo.tv.ui.PanelHeading
import ani.saikou.neo.tv.ui.PillText
import ani.saikou.neo.tv.ui.keepsArrowsIn
import coil3.compose.AsyncImage

internal const val PLAYER_EPISODES_TAG = "player-episodes"

internal fun drawerEpisodeTag(number: Int) = "player-episode-$number"

// From the design.
private val RowPadding = 8.dp
private val RowMinHeight = 78.dp
private val RowGap = 12.dp
private val PillGap = 8.dp
private val ThumbWidth = 112.dp
private val ThumbHeight = 63.dp
private val ThumbRadius = 9.dp
private const val PLACEHOLDER_DIM = 0.5f

/**
 * The episodes panel, over the video as it keeps playing. Focus starts on the one [playing][PlayRequest.episode], in its
 * range. Picking another calls [onPick], and picking the one playing just closes the panel through [onClose].
 */
@Composable
internal fun BoxScope.PlayerEpisodes(
    request: PlayRequest,
    list: EpisodeList,
    playback: Playback,
    onPick: (Int) -> Unit,
    onClose: () -> Unit,
) {
    // How far the playing episode had got when the panel opened.
    val watched = remember { if (playback.durationMs > 0) (playback.positionMs.toFloat() / playback.durationMs).coerceIn(0f, 1f) else 0f }
    val ranges = remember(list.episodes.size) { episodeRanges(list.episodes.size) }
    val startRange = remember { ranges.indexOfFirst { request.episode in it }.coerceAtLeast(0) }
    var range by remember { mutableIntStateOf(startRange) }
    val shown = ranges.getOrNull(range)?.let { list.episodes.subList(it.first - 1, it.last) } ?: list.episodes
    // One that isn't listed, such as an upcoming one left out, starts on the first.
    val start = remember { request.episode.takeIf { number -> shown.any { it.number == number } } ?: shown.first().number }
    val startFocus = remember { FocusRequester() }
    // The one before shows above it, as nearby episodes on either side.
    val rows = rememberLazyListState((shown.indexOfFirst { it.number == start } - 1).coerceAtLeast(0))
    LaunchedEffect(Unit) {
        // The list lays its rows out a frame after it's composed.
        withFrameNanos {}
        startFocus.requestFocus()
    }
    PanelDim()
    NeoPanel(Modifier.keepsArrowsIn().testTag(PLAYER_EPISODES_TAG)) {
        PanelHeading(stringResource(R.string.player_episodes), request.show.card.displayTitle())
        if (ranges.isNotEmpty()) Ranges(ranges, range) { range = it }
        PanelList(state = rows) {
            items(shown, key = { it.number }) { episode ->
                val playing = episode.number == request.episode
                EpisodeRow(
                    episode,
                    list.lineFor(episode.number, request.episode, request.progress),
                    list.isUpcoming(episode.number),
                    playing,
                    request.backdrop,
                    watched,
                    onClick = { if (playing) onClose() else onPick(episode.number) },
                    (if (episode.number == start) Modifier.focusRequester(startFocus) else Modifier)
                        .testTag(drawerEpisodeTag(episode.number)),
                )
            }
        }
    }
}

/** The ranges of a long series. Focus on one shows it, and Up from the list lands on the one shown. */
@Composable
private fun Ranges(
    ranges: List<IntRange>,
    shown: Int,
    onShow: (Int) -> Unit,
) {
    val pills = remember(ranges.size) { List(ranges.size) { FocusRequester() } }
    LazyRow(
        state = rememberLazyListState(shown),
        modifier =
            Modifier
                .focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Up) pills[shown].requestFocus() } }
                .focusGroup(),
        contentPadding = PaddingValues(vertical = PillGap / 2),
        horizontalArrangement = Arrangement.spacedBy(PillGap),
    ) {
        itemsIndexed(ranges) { index, each ->
            NeoPill(
                onClick = { onShow(index) },
                selected = index == shown,
                modifier = Modifier.focusRequester(pills[index]).onFocusChanged { if (it.isFocused) onShow(index) },
            ) { Text(stringResource(R.string.details_episode_range, each.first, each.last), style = PillText) }
        }
    }
}

/** An episode: its still with how much was watched, then its number with what there is to say of it, over its title. */
@Composable
private fun EpisodeRow(
    episode: AniZipEpisode,
    line: EpisodeLine,
    upcoming: Boolean,
    playing: Boolean,
    backdrop: String?,
    watched: Float,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    NeoRow(onClick, modifier, fill = if (playing) colors.row else Color.Transparent) { focused ->
        Row(
            Modifier.heightIn(min = RowMinHeight).padding(RowPadding),
            horizontalArrangement = Arrangement.spacedBy(RowGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(ThumbWidth, ThumbHeight).clip(RoundedCornerShape(ThumbRadius)).background(colors.bgHigh)) {
                val thumb = episode.thumb(backdrop)
                AsyncImage(thumb?.url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                if (thumb?.dimmed == true) Box(Modifier.matchParentSize().background(colors.bgBase.copy(alpha = PLACEHOLDER_DIM)))
                if (playing) WatchedLine(watched) else ThumbOverlay((line as? EpisodeLine.Marked)?.mark)
            }
            Column(Modifier.weight(1f)) {
                val number = stringResource(R.string.details_episode_number, episode.number)
                val about = lineText(episode, line, upcoming)
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(number) }
                        about?.let { append(" · $it") }
                    },
                    style = typography.caption,
                    color =
                        when {
                            focused -> colors.focusTextMuted
                            playing -> colors.accentText
                            else -> colors.textSecondary
                        },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                episode.title?.let { Text(it, style = typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

/** "Playing now", "Watched" (with a tick beside it), "12 min left", "Filler · 24 min", or else its length and when it aired or airs. */
@Composable
private fun lineText(
    episode: AniZipEpisode,
    line: EpisodeLine,
    upcoming: Boolean,
): String? =
    when (line) {
        EpisodeLine.Playing -> {
            stringResource(R.string.player_episode_playing)
        }

        is EpisodeLine.Marked -> {
            markText(line.mark)
        }

        is EpisodeLine.Kind -> {
            listOfNotNull(kindText(line.kind), episode.minutes?.let { duration(it) }).joinToString(" · ")
        }

        EpisodeLine.Plain -> {
            // There's only room for the date, which is what counts for one that isn't out.
            val shown = if (upcoming && episode.airDate != null) episode.copy(minutes = null) else episode
            shown.meta(film = false, upcoming)
        }
    }

@Composable
private fun markText(mark: EpisodeMark) =
    when (mark) {
        EpisodeMark.Watched -> stringResource(R.string.details_episode_watched)
        is EpisodeMark.InProgress -> stringResource(R.string.details_episode_left, mark.progress.minutesLeft)
    }

@Composable
private fun kindText(kind: EpisodeKind) =
    stringResource(
        when (kind) {
            EpisodeKind.Filler -> R.string.details_episode_filler
            EpisodeKind.Recap -> R.string.details_episode_recap
        },
    )
