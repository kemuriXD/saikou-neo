package ani.saikou.neo.tv.details

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.catalogue.EpisodeKind
import ani.saikou.neo.shared.details.EpisodeList
import ani.saikou.neo.shared.details.EpisodeMark
import ani.saikou.neo.shared.details.episodeGroups
import ani.saikou.neo.shared.details.episodeMark
import ani.saikou.neo.shared.details.nextToWatch
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.shared.playback.formatPlaybackTime
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.theme.WindowScrolling
import ani.saikou.neo.tv.ui.BlurTransformation
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoTab
import ani.saikou.neo.tv.ui.outToTheScreenEdge
import ani.saikou.neo.tv.ui.remembersFocus
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.transformations
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

internal fun episodeTag(number: Int) = "episode-$number"

internal const val EPISODE_RANGES_TAG = "episode-ranges"

internal const val EPISODE_THUMB_TAG = "episode-thumb"

internal const val NEXT_ENTRY_TAG = "next-entry"

private val RowThumbWidth = 128.dp
private val RowThumbHeight = 72.dp
private val TextRowHeight = 56.dp
private val ChipHeight = 36.dp

// Room above the first row and below the last.
private val ListRoom = 16.dp

// Room for a focused chip's growth and glow, which the ranges' fade would otherwise cut off.
private val GlowRoom = 24.dp

// The backdrop in place of a still is dimmed by half.
private const val PLACEHOLDER_DIM = 0.5f
private const val ROW_FOCUS_SCALE = 1.025f
private const val TRACK = 0.3f
private const val BADGE_FILL = 0.12f
private const val BADGE_TEXT = 0.85f
private const val RANGE_REST_MILLIS = 150L

// A hidden still is loaded this small, blurred, then stretched to the tile, so it scales up soft.
private const val BLUR_WIDTH = 64
private const val BLUR_HEIGHT = 36
private const val BLUR_RADIUS = 4
private const val BLUR_PASSES = 3

/**
 * The show's episodes: a line on how many there are, ranges to jump between, then a row for each. Rows have a still, a
 * title, the date and a line of synopsis when the catalogue knows them, or else "Episode 5". An episode with no still
 * shows the show's [backdrop], dimmed. Each says whether it's watched or how much is left, from [progress]. A film lists
 * itself, then its extras.
 *
 * The section opens on the range with the next episode to watch, which [nextFocus] focuses. Up or down into the list
 * lands on it too, while it's shown.
 *
 * Signed in, [aniList] is how many episodes AniList has watched, and the marks come from it (ADR 0052), with this TV's
 * own when [thisTvCounts] because watching here doesn't update AniList for the show (#722). With [onMenu],
 * holding OK or pressing Menu on an episode opens its menu, given where its row is on the screen.
 *
 * The section is at most [height] tall, the room left under the lifted tabs, so the last row ends on the screen.
 */
@Composable
internal fun EpisodesSection(
    list: EpisodeList,
    backdrop: String?,
    progress: WatchProgress?,
    nextFocus: FocusRequester,
    height: Dp,
    modifier: Modifier = Modifier,
    onPick: (AniZipEpisode) -> Unit = {},
    picked: Int? = null,
    pickedFocus: FocusRequester? = null,
    aniList: Int? = null,
    thisTvCounts: Boolean = false,
    onMenu: ((AniZipEpisode, Rect) -> Unit)? = null,
    toNext: Boolean = false,
    onToNext: (focused: Boolean) -> Unit = {},
    hideSpoilers: Boolean = false,
    nextEntry: Boolean = false,
    onNextEntry: () -> Unit = {},
) {
    val dimensions = NeoTheme.dimensions
    val groups = remember(list) { episodeGroups(list) }
    val ranges = remember(groups) { groups.map { it.range } }
    val next = list.nextToWatch(progress)
    var range by rememberSaveable { mutableIntStateOf(ranges.indexOfFirst { next in it }.coerceAtLeast(0)) }
    // The range focus is on. It's marked as chosen at once, but its episodes show once focus rests there, so holding
    // Right doesn't rebuild the list for every range it passes.
    var focusedRange by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(focusedRange) {
        val resting = focusedRange ?: return@LaunchedEffect
        delay(RANGE_REST_MILLIS)
        range = resting
    }
    // Set when Down leaves the ranges before the chosen one shows, for the list to take focus once it has.
    var intoList by remember { mutableStateOf(false) }
    val listFocus = remember { FocusRequester() }
    LaunchedEffect(intoList, range) {
        if (!intoList) return@LaunchedEffect
        // The list lays its new rows out a frame after it's composed.
        withFrameNanos {}
        listFocus.requestFocus()
        intoList = false
    }
    val shown = ranges.getOrNull(range)?.let { list.episodes.subList(it.first - 1, it.last) } ?: list.episodes
    val nextIndex = shown.indexOfFirst { it.number == next }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = nextIndex.coerceAtLeast(0))
    val rich = !list.film
    // One picked in the player's episodes drawer may be out of sight here, and Back returns focus to it.
    LaunchedEffect(picked) {
        val episode = picked ?: return@LaunchedEffect
        val into = ranges.indexOfFirst { episode in it }
        if (into >= 0) range = into
        val first = ranges.getOrNull(into)?.first ?: 1
        if (!listState.isVisible(episode - first)) listState.scrollToItem(episode - first)
    }
    // The main button asks for the next episode. Its range opens first, as the one open can be another, and then the
    // episode takes focus once its row is laid out. [onToNext] says whether it did.
    LaunchedEffect(toNext) {
        if (!toNext) return@LaunchedEffect
        val into = ranges.indexOfFirst { next in it }
        if (into >= 0) {
            range = into
            focusedRange = null
        }
        val at = list.episodes.indexOfFirst { it.number == next } - ((ranges.getOrNull(into)?.first ?: 1) - 1)
        withFrameNanos {}
        if (at >= 0 && !listState.isVisible(at)) listState.scrollToItem(at)
        withFrameNanos {}
        onToNext(nextFocus.requestFocus())
    }
    Column(modifier.heightIn(max = height), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // As wide as the rows, so the hint ends on their right edge.
        Row(Modifier.width(RowWidth), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = list.header(),
                style = NeoTheme.typography.label.copy(fontWeight = FontWeight.Normal),
                color = NeoTheme.colors.textMuted,
                modifier = Modifier.weight(1f),
            )
            if (onMenu != null) MarkHint()
        }
        if (ranges.isNotEmpty() || nextEntry) {
            // Resting on a range shows it, with nothing to press. Up or down into them lands on the one shown.
            val chips = remember(ranges.size) { List(ranges.size) { FocusRequester() } }
            // The row runs to the screen's edges so focus can grow, but its chips keep to the margins: focus scrolls
            // them inside, and one partly past a margin fades out before the screen's edge.
            WindowScrolling(leading = dimensions.gridMargin, trailing = dimensions.gridMargin) {
                LazyRow(
                    modifier =
                        Modifier
                            .outToTheScreenEdge(dimensions.gridMargin)
                            .roomAboveAndBelow(GlowRoom)
                            .fadeAtTheEdges(dimensions.gridMargin)
                            .testTag(EPISODE_RANGES_TAG)
                            .onPreviewKeyEvent { event ->
                                val pending = focusedRange?.takeIf { it != range }
                                if (event.type != KeyEventType.KeyDown || event.key != Key.DirectionDown || pending == null) {
                                    return@onPreviewKeyEvent false
                                }
                                range = pending
                                intoList = true
                                true
                            }.focusProperties {
                                onEnter = {
                                    if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) {
                                        chips.getOrNull(range)?.requestFocus()
                                    }
                                }
                            }.focusGroup(),
                    contentPadding = PaddingValues(horizontal = dimensions.gridMargin, vertical = GlowRoom),
                    horizontalArrangement = Arrangement.spacedBy(dimensions.space2),
                ) {
                    itemsIndexed(groups) { index, group ->
                        NeoTab(
                            text =
                                group.season?.let { stringResource(R.string.details_episode_season, it) }
                                    ?: stringResource(R.string.details_episode_range, group.range.first, group.range.last),
                            selected = index == (focusedRange ?: range),
                            onClick = {},
                            modifier =
                                Modifier
                                    .focusRequester(chips[index])
                                    .remembersFocus("range-$index")
                                    .onFocusChanged { if (it.isFocused) focusedRange = index },
                            height = ChipHeight,
                        )
                    }
                    if (nextEntry) {
                        item {
                            NeoTab(
                                text = stringResource(R.string.details_next_entry),
                                selected = false,
                                onClick = onNextEntry,
                                // Resting here leaves the range as it was, so Down goes on to the list.
                                modifier = Modifier.testTag(NEXT_ENTRY_TAG).onFocusChanged { if (it.isFocused) focusedRange = null },
                                height = ChipHeight,
                            )
                        }
                    }
                }
            }
        }
        // Room above and below so a focused row's growth and glow aren't cut off. Focus keeps that room in sight, so
        // the first and last rows rest as far from the list's edges as the others do.
        WindowScrolling(leading = ListRoom, trailing = ListRoom) {
            LazyColumn(
                state = listState,
                modifier =
                    Modifier
                        .focusRequester(listFocus)
                        .focusProperties {
                            onEnter = {
                                val across = requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down
                                if (across && listState.isVisible(nextIndex)) nextFocus.requestFocus()
                            }
                        },
                verticalArrangement = Arrangement.spacedBy(if (rich) dimensions.space2 else 6.dp),
                contentPadding = PaddingValues(vertical = ListRoom),
            ) {
                items(shown, key = { it.number }) { episode ->
                    val mark = episodeMark(episode.number, progress, aniList, thisTvCounts)
                    val kind = list.kinds[episode.number]
                    // Kept without recomposing, for the menu to open beside the row.
                    val row = remember { RowBounds() }
                    val menu = onMenu?.let { open -> { open(episode, row.rect) } }
                    val rowModifier =
                        Modifier
                            .onGloballyPositioned { row.rect = it.boundsInRoot() }
                            .opensMenu(menu)
                            .then(if (episode.number == next) Modifier.focusRequester(nextFocus) else Modifier)
                            .then(if (episode.number == picked && pickedFocus != null) Modifier.focusRequester(pickedFocus) else Modifier)
                            .remembersFocus(episodeTag(episode.number))
                            .testTag(episodeTag(episode.number))
                    if (rich) {
                        EpisodeRow(
                            episode,
                            backdrop,
                            mark,
                            kind,
                            list.isUpcoming(episode.number),
                            modifier = rowModifier,
                            hidden = hideSpoilers && mark == null,
                            onClick = { onPick(episode) },
                            onLongClick = menu,
                        )
                    } else {
                        TextRow(
                            title = episode.title ?: stringResource(R.string.details_episode_number, episode.number),
                            meta = withSaved(mark, episode.meta(list.film, list.isUpcoming(episode.number))),
                            modifier = rowModifier,
                            mark = mark,
                            kind = kind,
                            onClick = { onPick(episode) },
                            onLongClick = menu,
                        )
                    }
                }
                if (list.extras.isNotEmpty()) {
                    item {
                        Text(
                            text = stringResource(R.string.details_extras).uppercase(),
                            style = NeoTheme.typography.overline,
                            color = NeoTheme.colors.pink,
                            modifier = Modifier.padding(top = dimensions.space2),
                        )
                    }
                    items(list.extras) { extra ->
                        TextRow(title = extra.title, meta = extra.minutes?.let { duration(it) })
                    }
                }
            }
        }
    }
}

private class RowBounds {
    var rect: Rect = Rect.Zero
}

// Remotes with a Menu key open the episode menu with it, for anyone who finds holding OK hard.
private fun Modifier.opensMenu(menu: (() -> Unit)?) =
    if (menu == null) {
        this
    } else {
        onPreviewKeyEvent { event ->
            if (event.key != Key.Menu) return@onPreviewKeyEvent false
            if (event.type == KeyEventType.KeyUp) menu()
            true
        }
    }

private fun LazyListState.isVisible(index: Int) = layoutInfo.visibleItemsInfo.any { it.index == index }

/** Lays out [room] taller at the top and bottom, without taking up the room, so what's drawn there isn't cut off. */
private fun Modifier.roomAboveAndBelow(room: Dp) =
    layout { measurable, constraints ->
        val extra = room.roundToPx()
        val placeable = measurable.measure(constraints.offset(vertical = 2 * extra))
        layout(placeable.width, placeable.height - 2 * extra) { placeable.place(0, -extra) }
    }

/** Fades what's drawn out across the [width] at each side, to nothing at the edges. */
private fun Modifier.fadeAtTheEdges(width: Dp) =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val fade = width.toPx() / size.width
            drawRect(
                brush =
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        fade to Color.Black,
                        1f - fade to Color.Black,
                        1f to Color.Transparent,
                    ),
                blendMode = BlendMode.DstIn,
            )
        }

/** Such as "37 episodes", "12 episodes · 4 aired", or "201 episodes so far". */
@Composable
private fun EpisodeList.header(): String {
    val count =
        when {
            film && extras.isNotEmpty() -> {
                stringResource(R.string.details_film) + " · " + pluralStringResource(R.plurals.details_extras, extras.size, extras.size)
            }

            film -> {
                stringResource(R.string.details_film)
            }

            countSoFar -> {
                pluralStringResource(R.plurals.details_episodes_so_far, count, count)
            }

            else -> {
                pluralStringResource(R.plurals.details_episode_count, count, count)
            }
        }
    return when {
        film -> count
        aired < this.count -> count + " · " + pluralStringResource(R.plurals.details_episodes_aired, aired, aired)
        else -> count
    }
}

/** What an episode's tile shows: its still, or else the show's backdrop, dimmed so it isn't taken for a still. */
internal data class EpisodeThumb(
    val url: String,
    val dimmed: Boolean,
)

internal fun AniZipEpisode.thumb(backdrop: String?): EpisodeThumb? =
    thumbnail?.let { EpisodeThumb(it, dimmed = false) } ?: backdrop?.let { EpisodeThumb(it, dimmed = true) }

/**
 * An episode: its still with a line for how much was watched, "1 · Rebirth", its length and date, a line of its
 * synopsis, and how far this TV got in it. What the catalogue doesn't know is left out.
 */
@Composable
private fun EpisodeRow(
    episode: AniZipEpisode,
    backdrop: String?,
    mark: EpisodeMark?,
    kind: EpisodeKind?,
    upcoming: Boolean,
    modifier: Modifier = Modifier,
    hidden: Boolean = false,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    val dimensions = NeoTheme.dimensions
    RowSurface(modifier, onClick, onLongClick) {
        Row(
            Modifier.padding(start = dimensions.space2, top = dimensions.space2, end = dimensions.space4, bottom = dimensions.space2),
            horizontalArrangement = Arrangement.spacedBy(dimensions.space4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val thumb = episode.thumb(backdrop)
            Box(
                Modifier
                    .size(RowThumbWidth, RowThumbHeight)
                    .clip(RoundedCornerShape(dimensions.radiusSm))
                    .background(NeoTheme.colors.surfaceRaised)
                    .testTag(EPISODE_THUMB_TAG),
            ) {
                // A real still of an episode not watched yet is loaded small and blurred, which works on every Android version,
                // as Modifier.blur does nothing before Android 12.
                val blurred = hidden && thumb?.dimmed == false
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
                if (thumb?.dimmed == true) Box(Modifier.matchParentSize().background(NeoTheme.colors.ink.copy(alpha = PLACEHOLDER_DIM)))
                ThumbOverlay(mark)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val title =
                    episode.title?.takeUnless { hidden }?.let {
                        stringResource(
                            R.string.details_episode_titled,
                            episode.number,
                            it,
                        )
                    }
                Text(
                    text = title ?: stringResource(R.string.details_episode_number, episode.number),
                    style = NeoTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                withSaved(mark, episode.meta(film = false, upcoming))?.let { Meta(it) }
                episode.synopsis?.takeUnless { hidden }?.let {
                    Text(
                        text = it,
                        style = NeoTheme.typography.label.copy(fontWeight = FontWeight.Normal),
                        color = LocalContentColor.current.copy(alpha = MUTED),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Badge(mark, kind)
        }
    }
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
 * Watched with a tick, or how much is left in pink. An episode not started here says whether it's filler or a recap, if MAL
 * says so.
 */
@Composable
private fun Badge(
    mark: EpisodeMark?,
    kind: EpisodeKind?,
) {
    val colors = NeoTheme.colors
    val resume = mark is EpisodeMark.InProgress
    val content = LocalContentColor.current
    val text =
        when {
            mark == EpisodeMark.Watched -> stringResource(R.string.details_episode_watched)
            mark is EpisodeMark.InProgress -> stringResource(R.string.details_episode_left, mark.progress.minutesLeft)
            kind == EpisodeKind.Filler -> stringResource(R.string.details_episode_filler)
            kind == EpisodeKind.Recap -> stringResource(R.string.details_episode_recap)
            else -> return
        }
    val tint = if (resume) colors.ink else content.copy(alpha = BADGE_TEXT)
    Row(
        Modifier
            .background(if (resume) colors.pink else content.copy(alpha = BADGE_FILL), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (mark == EpisodeMark.Watched) Icon(NeoIcons.Tick, contentDescription = null, tint = tint, modifier = Modifier.size(12.dp))
        Text(
            text = text,
            style = NeoTheme.typography.caption.copy(fontWeight = FontWeight.Bold),
            color = tint,
            maxLines = 1,
        )
    }
}

/** A row with no still: the title and length. */
@Composable
private fun TextRow(
    title: String,
    meta: String?,
    modifier: Modifier = Modifier,
    mark: EpisodeMark? = null,
    kind: EpisodeKind? = null,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
) {
    val dimensions = NeoTheme.dimensions
    RowSurface(modifier.heightIn(min = TextRowHeight), onClick, onLongClick) {
        Row(
            Modifier.heightIn(min = TextRowHeight).padding(horizontal = dimensions.space4, vertical = dimensions.space2),
            horizontalArrangement = Arrangement.spacedBy(dimensions.space4),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(text = title, style = NeoTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                meta?.let { Meta(it) }
            }
            Badge(mark, kind)
        }
    }
}

@Composable
private fun Meta(text: String) =
    Text(text = text, style = NeoTheme.typography.caption, color = LocalContentColor.current.copy(alpha = MUTED), maxLines = 1)

/** A row's box: see-through surface at rest; paper, a glow and a little growth on focus. */
@Composable
private fun RowSurface(
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.width(RowWidth),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(dimensions.radiusLg)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = colors.surfaceScrim,
                contentColor = colors.paper,
                focusedContainerColor = colors.focus,
                focusedContentColor = colors.onFocus,
                pressedContainerColor = colors.focus,
                pressedContentColor = colors.onFocus,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = ROW_FOCUS_SCALE),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(Color.White.copy(alpha = 0.28f), dimensions.glowFocus)),
    ) {
        Box { content() }
    }
}

// The rows span the grid's content width.
private val RowWidth: Dp = 844.dp
private const val MUTED = 0.72f

/** [meta] after where this TV stopped, for the episode in progress: "Position saved on this TV · 12:04 · 23 min". */
@Composable
private fun withSaved(
    mark: EpisodeMark?,
    meta: String?,
): String? {
    val progress = (mark as? EpisodeMark.InProgress)?.progress ?: return meta
    val saved = stringResource(R.string.details_position_saved, formatPlaybackTime(progress.watched.inWholeMilliseconds))
    return listOfNotNull(saved, meta).joinToString(" · ")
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

private fun AirDate.calendar(): Calendar = Calendar.getInstance().apply { set(year, month - 1, day, 0, 0, 0) }

internal fun AirDate.format(): String = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(calendar().time)
