package ani.saikou.neo.tv.details

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.details.EpisodeGroup
import ani.saikou.neo.shared.details.EpisodeList
import ani.saikou.neo.shared.details.episodeGroups
import ani.saikou.neo.shared.details.episodeMark
import ani.saikou.neo.shared.details.nextToWatch
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.theme.WindowScrolling
import ani.saikou.neo.tv.ui.NeoPill
import ani.saikou.neo.tv.ui.PillText
import ani.saikou.neo.tv.ui.outToTheScreenEdge
import ani.saikou.neo.tv.ui.remembersFocus
import kotlinx.coroutines.delay

internal fun episodeTag(number: Int) = "episode-$number"

internal const val EPISODE_RANGES_TAG = "episode-ranges"

internal const val EPISODE_LIST_TAG = "episode-list"

internal const val NEXT_ENTRY_TAG = "next-entry"

internal const val NEWEST_FIRST_TAG = "newest-first"

// From the design: rows 6 dp apart, with the episode that has focus 32 dp beside them.
private val RowGap = 6.dp
private val PreviewGap = 32.dp
private val RangeGap = 8.dp
private val RangesToList = 12.dp

// The list starts a little lower under the tabs than the ranges do.
private val ListTop = 6.dp

// Room above the first row and below the last, where a focused row's shadow falls.
private val ListRoom = 16.dp

// Room for a focused pill's growth and shadow, which the ranges' fade would otherwise cut off.
private val GlowRoom = 24.dp
private const val RANGE_REST_MILLIS = 150L

/** When a show's episodes come out, for [EpisodesSection]: [newest] came out in the last few days, if any did. */
internal data class EpisodeTimes(
    val airsAt: (episode: Int) -> Long? = { null },
    val newest: Int? = null,
)

/**
 * The show's episodes, with the one focus is on shown larger beside them: its still, date and summary. A long series has
 * ranges to jump between over the list, and Newest first, which turns it round and opens on the newest. Each row says
 * whether it's watched or how much is left, from [progress]. A film lists itself, then its extras.
 *
 * The section opens on the range with the next episode to watch, which [nextFocus] focuses. Up or down into the list
 * lands on it too, while it's shown.
 *
 * Signed in, [aniList] is how many episodes AniList has watched, and the marks come from it (ADR 0052), with this TV's
 * own when [thisTvCounts] because watching here doesn't update AniList for the show (#722). Holding OK or pressing Menu
 * on an episode calls [onMenu]. With [hideSpoilers], an episode not watched yet keeps its title, still and summary back.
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
    onMenu: ((AniZipEpisode) -> Unit)? = null,
    hideSpoilers: Boolean = false,
    times: EpisodeTimes = EpisodeTimes(),
    nextEntry: Boolean = false,
    onNextEntry: () -> Unit = {},
) {
    val dimensions = NeoTheme.dimensions
    val groups = remember(list) { episodeGroups(list) }
    val ranges = remember(groups) { groups.map { it.range } }
    val next = list.nextToWatch(progress)
    var range by rememberSaveable { mutableIntStateOf(ranges.indexOfFirst { next in it }.coerceAtLeast(0)) }
    var newestFirst by rememberSaveable { mutableStateOf(false) }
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
    val inRange = ranges.getOrNull(range)?.let { list.episodes.subList(it.first - 1, it.last) } ?: list.episodes
    val shown = if (newestFirst) inRange.asReversed() else inRange
    val nextIndex = shown.indexOfFirst { it.number == next }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = nextIndex.coerceAtLeast(0))

    // What the list last showed, so coming back to Details doesn't move it.
    var listedFor by rememberSaveable { mutableStateOf(range to newestFirst) }

    // Opens [episode]'s range, and says where in it the episode is.
    fun open(episode: Int): Int {
        val into = ranges.indexOfFirst { episode in it }
        if (into >= 0) range = into
        val all = ranges.getOrNull(into) ?: 1..list.episodes.size
        listedFor = range to newestFirst
        return if (newestFirst) all.last - episode else episode - all.first
    }
    // Another range starts on the next episode when it's in it, and otherwise on its first.
    LaunchedEffect(range, newestFirst) {
        if (listedFor == (range to newestFirst)) return@LaunchedEffect
        listedFor = range to newestFirst
        listState.scrollToItem(nextIndex.coerceAtLeast(0))
    }
    // This TV's place can be read, or move on, after the list opens (#480). The list goes to the new next episode, unless
    // the viewer is in it.
    var inside by remember { mutableStateOf(false) }
    var openedFor by rememberSaveable { mutableStateOf(next) }
    LaunchedEffect(next) {
        if (next == openedFor) return@LaunchedEffect
        openedFor = next
        if (next != null && !inside) listState.scrollToItem(open(next).coerceAtLeast(0))
    }
    // One picked in the player's episodes drawer may be out of sight here, and Back returns focus to it.
    LaunchedEffect(picked) {
        val at = open(picked ?: return@LaunchedEffect)
        if (!listState.isVisible(at)) listState.scrollToItem(at.coerceAtLeast(0))
    }
    // The episode shown larger. Passing over rows quickly doesn't load every still on the way.
    var focused by remember { mutableStateOf(next) }
    var resting by remember { mutableStateOf(next) }
    LaunchedEffect(focused) {
        delay(RANGE_REST_MILLIS)
        resting = focused
    }

    // One for each pill over the list. With only Next entry up there, that's its own.
    val pills = remember(ranges.size) { List(ranges.size.coerceAtLeast(1)) { FocusRequester() } }
    val hasPills = ranges.isNotEmpty() || nextEntry

    fun mark(episode: AniZipEpisode) = episodeMark(episode.number, progress, aniList, thisTvCounts)
    Column(
        modifier.heightIn(max = height).onFocusChanged { inside = it.hasFocus },
        verticalArrangement = Arrangement.spacedBy(RangesToList - ListRoom),
    ) {
        if (hasPills) {
            Ranges(
                groups = groups,
                pills = pills,
                shown = range,
                focused = focusedRange,
                onFocus = { focusedRange = it },
                newestFirst = newestFirst,
                onNewestFirst = {
                    newestFirst = !newestFirst
                    range = if (newestFirst) ranges.lastIndex else ranges.indexOfFirst { next in it }.coerceAtLeast(0)
                },
                onNextEntry = onNextEntry.takeIf { nextEntry },
                modifier =
                    Modifier.onPreviewKeyEvent { event ->
                        val pending = focusedRange?.takeIf { it != range }
                        if (event.type != KeyEventType.KeyDown || event.key != Key.DirectionDown || pending == null) {
                            return@onPreviewKeyEvent false
                        }
                        range = pending
                        intoList = true
                        true
                    },
            )
        }
        Row(
            // Without ranges, the rows start just under the tabs, and the room over them reaches up beside the tabs.
            if (hasPills) Modifier else Modifier.raisedBy(ListRoom - ListTop),
            horizontalArrangement = Arrangement.spacedBy(PreviewGap),
        ) {
            // Room above and below so a focused row's shadow isn't cut off. Focus keeps that room in sight, so the first
            // and last rows rest as far from the list's edges as the others do.
            BoxWithConstraints(Modifier.width(EpisodeRowWidth)) {
                // What's left under the last whole row that fits. Kept free there, the list opens and stops with a whole
                // row at the top. Extras are another height.
                val spare = (maxHeight - ListRoom + RowGap).value % (EpisodeRowHeight + RowGap).value
                val below = if (list.extras.isEmpty() && constraints.hasBoundedHeight) spare.dp else ListRoom
                WindowScrolling(leading = ListRoom, trailing = below) {
                    LazyColumn(
                        state = listState,
                        modifier =
                            Modifier
                                .width(EpisodeRowWidth)
                                .fadeAbove(listState, ListRoom)
                                .testTag(EPISODE_LIST_TAG)
                                .focusRequester(listFocus)
                                .focusProperties {
                                    onEnter = {
                                        val across =
                                            requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down
                                        when {
                                            // Down from the tabs. The pills are between, but reach so far to the right that
                                            // the list counts as nearer.
                                            hasPills && !inside && requestedFocusDirection == FocusDirection.Down -> {
                                                pills[range.coerceIn(pills.indices)].requestFocus()
                                            }

                                            across && listState.isVisible(nextIndex) -> {
                                                nextFocus.requestFocus()
                                            }
                                        }
                                    }
                                },
                        verticalArrangement = Arrangement.spacedBy(RowGap),
                        contentPadding = PaddingValues(top = ListRoom, bottom = below),
                    ) {
                        items(shown, key = { it.number }) { episode ->
                            val menu = onMenu?.let { open -> { open(episode) } }
                            EpisodeRow(
                                episode = episode,
                                film = list.film,
                                backdrop = backdrop,
                                mark = mark(episode),
                                line = list.line(episode, mark(episode), times),
                                hidden = hideSpoilers && mark(episode) == null,
                                onClick = { onPick(episode) },
                                onLongClick = menu,
                                modifier =
                                    Modifier
                                        .opensMenu(menu)
                                        .then(if (episode.number == next) Modifier.focusRequester(nextFocus) else Modifier)
                                        .then(
                                            if (episode.number == picked && pickedFocus != null) {
                                                Modifier.focusRequester(pickedFocus)
                                            } else {
                                                Modifier
                                            },
                                        ).remembersFocus(episodeTag(episode.number))
                                        .onFocusChanged { if (it.isFocused) focused = episode.number }
                                        .testTag(episodeTag(episode.number)),
                            )
                        }
                        if (list.extras.isNotEmpty()) {
                            item {
                                Text(
                                    text = stringResource(R.string.details_extras),
                                    style = NeoTheme.typography.rowTitle,
                                    color = NeoTheme.colors.textPrimary,
                                    modifier = Modifier.padding(top = dimensions.space3, bottom = dimensions.space1),
                                )
                            }
                            items(list.extras) { ExtraRow(it) }
                        }
                    }
                }
            }
            // The next episode while focus is still on the tabs, and the range's first once it's out of the range.
            val preview = shown.firstOrNull { it.number == resting } ?: shown.getOrNull(nextIndex) ?: shown.firstOrNull()
            if (preview != null) {
                EpisodePreview(
                    episode = preview,
                    film = list.film,
                    backdrop = backdrop,
                    mark = mark(preview),
                    upcoming = list.isUpcoming(preview.number),
                    hidden = hideSpoilers && mark(preview) == null,
                    hint = onMenu != null,
                    // Shorter under the pills, so there's room for the summary.
                    pictureHeight = if (hasPills) ShortPreviewHeight else PreviewHeight,
                    modifier = Modifier.padding(vertical = ListRoom),
                )
            }
        }
    }
}

/**
 * The pills over a long series: one for each range, which shows once focus rests on it, with nothing to press. Then the
 * next show in the series, with [onNextEntry], and Newest first. Up or down into them lands on the range that's [shown].
 */
@Composable
private fun Ranges(
    groups: List<EpisodeGroup>,
    pills: List<FocusRequester>,
    shown: Int,
    focused: Int?,
    onFocus: (Int?) -> Unit,
    newestFirst: Boolean,
    onNewestFirst: () -> Unit,
    onNextEntry: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val dimensions = NeoTheme.dimensions
    // The row runs to the screen's right edge, but its pills keep to the margin there: focus scrolls them inside.
    WindowScrolling(leading = PillRoom, trailing = dimensions.safeX) {
        LazyRow(
            modifier =
                modifier
                    // A group of its own, outside the room, so Up from the list finds it where the pills are.
                    .focusProperties {
                        onEnter = {
                            if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) {
                                pills[shown.coerceIn(pills.indices)].requestFocus()
                            }
                        }
                    }.focusGroup()
                    .outToTheScreenEdge(PillRoom)
                    .roomAboveAndBelow(GlowRoom)
                    .fadeAtTheEdges(PillRoom, dimensions.safeX)
                    .testTag(EPISODE_RANGES_TAG),
            contentPadding = PaddingValues(start = PillRoom, top = GlowRoom, end = dimensions.safeX, bottom = GlowRoom),
            horizontalArrangement = Arrangement.spacedBy(RangeGap),
        ) {
            itemsIndexed(groups) { index, group ->
                NeoPill(
                    onClick = {},
                    selected = index == (focused ?: shown),
                    modifier =
                        Modifier
                            .focusRequester(pills[index])
                            .remembersFocus("range-$index")
                            .onFocusChanged { if (it.isFocused) onFocus(index) },
                ) {
                    Text(
                        text =
                            group.season?.let { stringResource(R.string.details_episode_season, it) }
                                ?: stringResource(R.string.details_episode_range, group.range.first, group.range.last),
                        style = PillText,
                    )
                }
            }
            // Resting on these leaves the range as it was, so Down goes on to the list.
            if (onNextEntry != null) {
                item {
                    NeoPill(
                        onClick = onNextEntry,
                        selected = false,
                        modifier =
                            (if (groups.isEmpty()) Modifier.focusRequester(pills.first()) else Modifier)
                                .testTag(NEXT_ENTRY_TAG)
                                .onFocusChanged { if (it.isFocused) onFocus(null) },
                    ) { Text(stringResource(R.string.details_next_entry), style = PillText) }
                }
            }
            if (groups.isNotEmpty()) {
                item {
                    NeoPill(
                        onClick = onNewestFirst,
                        selected = newestFirst,
                        modifier = Modifier.testTag(NEWEST_FIRST_TAG).onFocusChanged { if (it.isFocused) onFocus(null) },
                    ) { Text(stringResource(R.string.details_newest_first), style = PillText) }
                }
            }
        }
    }
}

// Left of the first pill, between it and the sidebar.
private val PillRoom = 16.dp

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

/** Starts [up] higher, and is that much taller, so the foot stays where it was. */
private fun Modifier.raisedBy(up: Dp) =
    layout { measurable, constraints ->
        val extra = up.roundToPx()
        val placeable = measurable.measure(constraints.offset(vertical = extra))
        layout(placeable.width, placeable.height - extra) { placeable.place(0, -extra) }
    }

/** Lays out [room] taller at the top and bottom, without taking up the room, so what's drawn there isn't cut off. */
private fun Modifier.roomAboveAndBelow(room: Dp) =
    layout { measurable, constraints ->
        val extra = room.roundToPx()
        val placeable = measurable.measure(constraints.offset(vertical = 2 * extra))
        layout(placeable.width, placeable.height - 2 * extra) { placeable.place(0, -extra) }
    }

/** Fades rows that have scrolled up out over the top [room], so they don't show behind the pills or the tabs. */
private fun Modifier.fadeAbove(
    list: LazyListState,
    room: Dp,
) = graphicsLayer { compositingStrategy = if (list.canScrollBackward) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
    .drawWithContent {
        drawContent()
        if (list.canScrollBackward) {
            drawRect(
                Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color.Black, endY = room.toPx()),
                blendMode = BlendMode.DstIn,
            )
        }
    }

/** Fades what's drawn out across [left] and [right] at the sides, to nothing at the edges. */
private fun Modifier.fadeAtTheEdges(
    left: Dp,
    right: Dp,
) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            brush =
                Brush.horizontalGradient(
                    0f to Color.Transparent,
                    left.toPx() / size.width to Color.Black,
                    1f - right.toPx() / size.width to Color.Black,
                    1f to Color.Transparent,
                ),
            blendMode = BlendMode.DstIn,
        )
    }
