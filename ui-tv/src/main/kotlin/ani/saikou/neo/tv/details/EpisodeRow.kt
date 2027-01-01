package ani.saikou.neo.tv.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.catalogue.AniZipExtra
import ani.saikou.neo.shared.catalogue.EpisodeKind
import ani.saikou.neo.shared.details.EpisodeList
import ani.saikou.neo.shared.details.EpisodeMark
import ani.saikou.neo.shared.playback.formatPlaybackTime
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.BlurTransformation
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoRow
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.transformations
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

internal const val EPISODE_THUMB_TAG = "episode-thumb"

internal const val EPISODE_PREVIEW_TAG = "episode-preview"

// From the design: a 72 dp row with its still 7 dp in, and the larger one 338 dp wide.
internal val EpisodeRowWidth = 430.dp
internal val EpisodeRowHeight = 72.dp
private val RowPadding = 7.dp
private val RowPaddingEnd = 14.dp
private val RowGap = 14.dp
private val StillWidth = 104.dp
private val StillHeight = 58.dp
private val StillCorner = 9.dp
private val TickSize = 18.dp
private val ProgressHeight = 4.dp
private val ExtraHeight = 48.dp
private val PreviewWidth = 338.dp
internal val PreviewHeight = 190.dp
internal val ShortPreviewHeight = 160.dp
private val PreviewCorner = 18.dp
private const val SUMMARY_LINES = 5

// The backdrop in place of a still is dimmed by half.
private const val PLACEHOLDER_DIM = 0.5f
private const val TRACK = 0.3f

// A hidden still is loaded this small, blurred, then stretched to the tile, so it scales up soft.
private const val BLUR_WIDTH = 64
private const val BLUR_HEIGHT = 36
private const val BLUR_RADIUS = 4
private const val BLUR_PASSES = 3

/** What an episode's tile shows: its still, or else the show's backdrop, dimmed so it isn't taken for a still. */
internal data class EpisodeThumb(
    val url: String,
    val dimmed: Boolean,
)

internal fun AniZipEpisode.thumb(backdrop: String?): EpisodeThumb? =
    thumbnail?.let { EpisodeThumb(it, dimmed = false) } ?: backdrop?.let { EpisodeThumb(it, dimmed = true) }

/**
 * An episode in the list: its still, "Episode 5 · 24 min · Watched" from [line], and its title, with a tick once it's
 * watched. One with no title known, or [hidden] until it's watched, has its number in the title's place.
 */
@Composable
internal fun EpisodeRow(
    episode: AniZipEpisode,
    film: Boolean,
    backdrop: String?,
    mark: EpisodeMark?,
    line: String?,
    hidden: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) = NeoRow(onClick, modifier.width(EpisodeRowWidth), onLongClick = onLongClick) { focused ->
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    Row(
        Modifier.height(EpisodeRowHeight).padding(start = RowPadding, end = RowPaddingEnd),
        horizontalArrangement = Arrangement.spacedBy(RowGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(StillWidth, StillHeight).clip(RoundedCornerShape(StillCorner)).testTag(EPISODE_THUMB_TAG)) {
            Still(episode, backdrop, hidden)
            if (mark is EpisodeMark.InProgress) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(ProgressHeight)
                        .background(colors.glassHigh),
                ) {
                    Box(Modifier.fillMaxWidth(mark.progress.fraction).fillMaxHeight().background(colors.accentFill))
                }
            }
        }
        val name = if (film) stringResource(R.string.details_film) else stringResource(R.string.details_episode_number, episode.number)
        val title = episode.title?.takeUnless { hidden }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            val muted = if (focused) colors.focusTextMuted else colors.textSecondary
            val small =
                buildAnnotatedString {
                    if (title != null) withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(name) }
                    if (title != null && line != null) append(" · ")
                    line?.let(::append)
                }
            if (small.isNotEmpty()) Text(small, style = typography.caption, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(title ?: name, style = typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (mark == EpisodeMark.Watched) {
            Icon(
                NeoIcons.Tick,
                contentDescription = null,
                tint = if (focused) colors.focusText else colors.accentText,
                modifier = Modifier.size(TickSize),
            )
        }
    }
}

/** One of a film's extras, such as its making-of: its title and length. There's nothing to play. */
@Composable
internal fun ExtraRow(extra: AniZipExtra) =
    NeoRow(onClick = {}, Modifier.width(EpisodeRowWidth)) { focused ->
        Row(
            Modifier.height(ExtraHeight).padding(horizontal = RowPaddingEnd),
            horizontalArrangement = Arrangement.spacedBy(RowGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                extra.title,
                style = NeoTheme.typography.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            extra.minutes?.let {
                Text(
                    duration(it),
                    style = NeoTheme.typography.caption,
                    color = if (focused) NeoTheme.colors.focusTextMuted else NeoTheme.colors.textSecondary,
                )
            }
        }
    }

/**
 * The episode focus is on, beside the list: its still, "Episode 7 · 24 min · 6 March", its title and its summary. One
 * in progress says its place is saved on this TV. With [hint], a line says what holding OK does.
 */
@Composable
internal fun EpisodePreview(
    episode: AniZipEpisode,
    film: Boolean,
    backdrop: String?,
    mark: EpisodeMark?,
    upcoming: Boolean,
    hidden: Boolean,
    hint: Boolean,
    pictureHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    Column(modifier.width(PreviewWidth).testTag(EPISODE_PREVIEW_TAG), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(PreviewWidth, pictureHeight).clip(RoundedCornerShape(PreviewCorner))) { Still(episode, backdrop, hidden) }
        val date =
            episode.airDate?.short()?.let {
                when {
                    upcoming -> stringResource(R.string.details_airs_on, it)
                    film -> stringResource(R.string.details_released_on, it)
                    else -> it
                }
            }
        val name = if (film) stringResource(R.string.details_film) else stringResource(R.string.details_episode_number, episode.number)
        Text(
            listOfNotNull(name, episode.minutes?.let { duration(it) }, date).joinToString(" · "),
            style = typography.captionStrong,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        episode.title?.takeUnless { hidden }?.let {
            Text(it, style = typography.rowTitle, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        (mark as? EpisodeMark.InProgress)?.progress?.let {
            Text(
                stringResource(R.string.details_position_saved, formatPlaybackTime(it.watched.inWholeMilliseconds)),
                style = typography.caption,
                color = colors.accentText,
                maxLines = 1,
            )
        }
        episode.synopsis?.takeUnless { hidden }?.let {
            // As many whole lines as fit over the hint.
            Text(
                it,
                style = typography.body,
                color = colors.textSecondary,
                maxLines = SUMMARY_LINES,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        if (hint) MarkHint(after = stringResource(R.string.details_hold_hint_after))
    }
}

/**
 * [episode]'s still, filling the box it's in, or the show's [backdrop] dimmed. A real still that's [hidden] is loaded
 * small and blurred, which works on every Android version, as Modifier.blur does nothing before Android 12.
 */
@Composable
private fun BoxScope.Still(
    episode: AniZipEpisode,
    backdrop: String?,
    hidden: Boolean,
) {
    val colors = NeoTheme.colors
    val thumb = episode.thumb(backdrop)
    val blurred = hidden && thumb?.dimmed == false
    Box(Modifier.matchParentSize().background(colors.bgHigh))
    AsyncImage(
        model =
            if (blurred) {
                ImageRequest
                    .Builder(LocalPlatformContext.current)
                    .data(thumb.url)
                    .size(BLUR_WIDTH, BLUR_HEIGHT)
                    .transformations(BlurTransformation(BLUR_RADIUS, BLUR_PASSES))
                    .build()
            } else {
                thumb?.url
            },
        contentDescription = null,
        contentScale = ContentScale.Crop,
        filterQuality = if (blurred) FilterQuality.High else FilterQuality.Medium,
        modifier = Modifier.matchParentSize(),
    )
    if (thumb?.dimmed == true) Box(Modifier.matchParentSize().background(colors.bgBase.copy(alpha = PLACEHOLDER_DIM)))
}

/**
 * What a row says after the episode's number: how long it is and whether it's watched, new, filler or a recap. One in
 * progress says how much is left, and one still to come says when it airs. Only an episode that isn't out says so,
 * whatever its date (#599).
 */
@Composable
internal fun EpisodeList.line(
    episode: AniZipEpisode,
    mark: EpisodeMark?,
    times: EpisodeTimes,
): String? {
    val number = episode.number
    val length = episode.minutes?.let { duration(it) }
    val about =
        when {
            isUpcoming(number) -> return times.airsAt(number)?.let { airTime(it) }
                ?: episode.airDate?.let { stringResource(R.string.details_airs_on, it.short()) }
                ?: stringResource(R.string.details_status_not_out)

            mark is EpisodeMark.InProgress -> return stringResource(R.string.details_episode_left, mark.progress.minutesLeft)

            mark == EpisodeMark.Watched -> stringResource(R.string.details_episode_watched)

            film -> episode.airDate?.let { stringResource(R.string.details_released_on, it.short()) }

            number == times.newest -> stringResource(R.string.details_episode_new)

            kinds[number] == EpisodeKind.Filler -> stringResource(R.string.details_episode_filler)

            kinds[number] == EpisodeKind.Recap -> stringResource(R.string.details_episode_recap)

            else -> null
        }
    return listOfNotNull(length, about).joinToString(" · ").ifEmpty { null }
}

/** A veil over the still once the episode is watched, and a line for how much was. */
@Composable
internal fun BoxScope.ThumbOverlay(mark: EpisodeMark?) {
    if (mark == EpisodeMark.Watched) Box(Modifier.matchParentSize().background(NeoTheme.colors.ink.copy(alpha = PLACEHOLDER_DIM)))
    WatchedLine(
        when (mark) {
            EpisodeMark.Watched -> 1f
            is EpisodeMark.InProgress -> mark.progress.fraction
            null -> 0f
        },
    )
}

/** A line along the still's foot for how much of the episode was [watched], from 0 to 1. Nothing shows at 0. */
@Composable
internal fun BoxScope.WatchedLine(watched: Float) {
    if (watched <= 0f) return
    val colors = NeoTheme.colors
    val bar = RoundedCornerShape(50)
    Box(
        Modifier
            .align(Alignment.BottomCenter)
            .padding(start = 8.dp, end = 8.dp, bottom = 6.dp)
            .fillMaxWidth()
            .height(4.dp)
            .background(colors.paper.copy(alpha = TRACK), bar),
    ) {
        Box(Modifier.fillMaxWidth(watched).fillMaxHeight().background(colors.pink, bar))
    }
}

/**
 * Such as "23 min · Aired 4 Oct 2006", or "Released" for a film. Only an [upcoming] episode, one that isn't out yet,
 * says when it airs, so one already out never does, whatever its date (#599).
 */
@Composable
internal fun AniZipEpisode.meta(
    film: Boolean,
    upcoming: Boolean,
): String? {
    val date =
        airDate?.let {
            val res =
                when {
                    film -> R.string.details_released_on
                    upcoming -> R.string.details_airs_on
                    else -> R.string.details_aired_on
                }
            stringResource(res, it.format())
        }
    return listOfNotNull(minutes?.let { duration(it) }, date).joinToString(" · ").ifEmpty { null }
}

/** Such as "23 min", or "2 h 5 min". */
@Composable
internal fun duration(minutes: Int): String =
    if (minutes < 60) {
        stringResource(R.string.details_minutes, minutes)
    } else {
        stringResource(R.string.details_hours_minutes, minutes / 60, minutes % 60)
    }

internal fun AirDate.calendar(): Calendar = Calendar.getInstance().apply { set(year, month - 1, day, 0, 0, 0) }

internal fun AirDate.format(): String = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(calendar().time)
