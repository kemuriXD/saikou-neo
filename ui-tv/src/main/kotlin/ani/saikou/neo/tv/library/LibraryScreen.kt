package ani.saikou.neo.tv.library

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.library.EditDraft
import ani.saikou.neo.shared.library.EntryEditor
import ani.saikou.neo.shared.library.LibraryChoice
import ani.saikou.neo.shared.library.LibraryContent
import ani.saikou.neo.shared.library.LibraryFilter
import ani.saikou.neo.shared.library.LibraryList
import ani.saikou.neo.shared.library.LibraryShow
import ani.saikou.neo.shared.library.LibrarySort
import ani.saikou.neo.shared.library.LibraryState
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.BrowseArt
import ani.saikou.neo.tv.home.BrowseBackdrop
import ani.saikou.neo.tv.home.Skeleton
import ani.saikou.neo.tv.settings.SidePanel
import ani.saikou.neo.tv.settings.SlidingPanel
import ani.saikou.neo.tv.signin.ProfileAvatar
import ani.saikou.neo.tv.signin.ProfileSignedOutScreen
import ani.saikou.neo.tv.theme.KeylineScrolling
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoMessage
import ani.saikou.neo.tv.ui.NeoOptionRow
import ani.saikou.neo.tv.ui.NeoPill
import ani.saikou.neo.tv.ui.PanelDivider
import ani.saikou.neo.tv.ui.PanelHeading
import ani.saikou.neo.tv.ui.PillText
import ani.saikou.neo.tv.ui.popularArt
import ani.saikou.neo.tv.ui.today
import java.text.NumberFormat

/** What Library can ask for. */
class LibraryActions(
    val onPick: (LibraryList) -> Unit,
    val onFilter: (LibraryFilter) -> Unit,
    val onSort: (LibrarySort) -> Unit,
    /** Opens a show's Details. */
    val onOpen: (animeId: Int) -> Unit,
    val onRetry: () -> Unit,
    val onBrowse: () -> Unit,
    val onSignIn: () -> Unit,
    /** Whether shows can be edited: off in private mode, where nothing is sent to AniList. */
    val canEdit: Boolean = true,
    /** Whether MyAnimeList is connected, so the edit panel shows it. */
    val malConnected: Boolean = false,
    /** Sends a draft's changes. True when AniList took them all. */
    val onSave: suspend (EditDraft) -> Boolean = { true },
    /** Takes a show off your list. True when it went. */
    val onRemove: suspend (LibraryShow) -> Boolean = { true },
)

internal const val LIBRARY_GRID_TAG = "library-grid"
internal const val LIBRARY_ORDER_TAG = "library-order"
internal const val LIBRARY_ORDER_PANEL_TAG = "library-order-panel"

internal fun libraryPosterTag(index: Int) = "library-poster-$index"

internal fun libraryListTag(list: LibraryList) = "library-list-${list.name.lowercase()}"

// From the design (Figma "TV · Your list"): who you are at the top, the lists under it, and six posters across.
private val HeaderTop = 32.dp
private val AvatarSize = 48.dp
private val OrderTop = 39.dp
private val PillsTop = 98.dp
private val GridTop = 158.dp
private val MessageTop = 190.dp
private const val COLUMNS = 6
private const val SKELETONS = 12
private val ColumnGap = 9.dp
private val RowGap = 13.dp

// The grid clips what it scrolls, so it's this much bigger than the posters for the focused one's ring and shadow.
private val GridRoom = 24.dp

/**
 * Library (#676, #840): your AniList picture, name and art, a tab for each list, and the picked list's shows as a grid.
 * Back from a show's Details returns focus to the same poster. Holding OK on a poster opens its [EditEntryPanel].
 */
@Composable
fun LibraryScreen(
    state: LibraryState,
    account: AniListProfile,
    actions: LibraryActions,
    modifier: Modifier = Modifier,
    /** The time now in seconds since 1970, for how long ago the lists synced. */
    now: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    val content = state.content
    if (content is LibraryContent.SignedOut) {
        ProfileSignedOutScreen(onSignIn = actions.onSignIn)
        return
    }
    val dimensions = NeoTheme.dimensions
    val ready = content as? LibraryContent.Ready
    // The show with focus, so Back from Details returns to it. Not saved with focus itself: after recreation it's placed again.
    var focusedId by rememberSaveable { mutableStateOf<Int?>(null) }
    var onPoster by remember { mutableStateOf(false) }
    val listFocus = remember { FocusRequester() }
    val orderFocus = remember { FocusRequester() }
    val shows = ready?.shows.orEmpty()
    val target = focusedId?.takeIf { id -> shows.any { it.id == id } }
    var editor by remember { mutableStateOf<EntryEditor?>(null) }
    var closed by remember { mutableStateOf<EntryEditor?>(null) }
    val scope = rememberCoroutineScope()
    var refocus by remember { mutableIntStateOf(0) }
    LaunchedEffect(ready != null, target == null, editor == null) {
        // Nothing to go back to: focus starts on the picked list. It goes there too when the show it was on leaves the
        // list, as after changing its status.
        if (target == null && editor == null && (!onPoster || ready != null)) {
            onPoster = false
            val _ = runCatching { listFocus.requestFocus() }
        }
    }

    var ordering by remember { mutableStateOf(false) }
    // Set as the panel closes, to take focus back once the panel lets it go.
    var ordered by remember { mutableStateOf(false) }
    LaunchedEffect(ordered) {
        if (ordered) orderFocus.requestFocus()
        ordered = false
    }

    fun closeOrder() {
        ordering = false
        ordered = true
    }

    Box(modifier.fillMaxSize().background(NeoTheme.colors.bgBase)) {
        BrowseBackdrop(if (content is LibraryContent.Failed) popularArt() else ready?.profile?.bannerUrl, BrowseArt.Discover)
        Header(account.copy(avatarUrl = ready?.profile?.avatarUrl ?: account.avatarUrl), content)
        if (ready != null) {
            OrderButton(
                state.choice,
                onClick = { ordering = true },
                modifier = Modifier.align(Alignment.TopEnd).padding(top = OrderTop, end = dimensions.safeX).focusRequester(orderFocus),
            )
        }
        Row(
            Modifier
                .padding(start = dimensions.contentStart, top = PillsTop)
                .focusProperties { onEnter = { listFocus.requestFocus() } }
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LibraryList.entries.forEach { list ->
                ListTab(
                    list,
                    ready?.counts?.get(list),
                    selected = list == state.choice.list,
                    onClick = {
                        focusedId = null
                        actions.onPick(list)
                    },
                    modifier = if (list == state.choice.list) Modifier.focusRequester(listFocus) else Modifier,
                )
            }
        }
        val message = Modifier.padding(start = dimensions.contentStart, top = MessageTop)
        when (content) {
            is LibraryContent.Ready -> {
                if (content.shows.isEmpty()) {
                    Empty(
                        state.choice,
                        actions,
                        onShowAll = {
                            listFocus.requestFocus()
                            actions.onFilter(LibraryFilter.ALL)
                        },
                        message,
                    )
                } else {
                    Shows(
                        content,
                        state.choice,
                        onOpen = actions.onOpen,
                        target = target,
                        refocus = refocus,
                        onEdit =
                            if (actions.canEdit) {
                                { show ->
                                    val entry = EditDraft(show, content.profile.scoreFormat)
                                    closed = null
                                    editor = EntryEditor(entry, scope, ::today, save = actions.onSave, remove = actions.onRemove)
                                }
                            } else {
                                null
                            },
                        onFocused = { id ->
                            focusedId = id
                            onPoster = true
                        },
                    )
                }
            }

            is LibraryContent.Failed -> {
                Failed(actions, message)
            }

            else -> {
                Loading()
            }
        }
        // A change still on its way as the panel closed. If it doesn't get there, the panel comes back to say so.
        closed?.let { last ->
            val failed by last.failed.collectAsStateWithLifecycle()
            LaunchedEffect(last, failed) {
                if (failed && editor == null) editor = last
            }
        }
        editor?.let { open ->
            key(open) {
                EditEntryPanel(
                    open,
                    malConnected = actions.malConnected,
                    onOpen = {
                        editor = null
                        actions.onOpen(open.draft.value.show.id)
                    },
                    onRemoved = {
                        // Even after Back, as the show's poster is gone from the list. A panel opened since is left be.
                        if (editor == null || editor === open) {
                            editor = null
                            focusedId = null
                            val _ = runCatching { listFocus.requestFocus() }
                        }
                    },
                    onClose = {
                        editor = null
                        closed = open.takeUnless { it.failed.value }
                        // Back to the poster that was edited, not wherever focus falls when the panel goes.
                        refocus++
                    },
                )
            }
        }
        SlidingPanel(Unit.takeIf { ordering }) { _, active, motion ->
            OrderPanel(
                state.choice,
                syncedText(ready?.syncedAt ?: 0, now()),
                active,
                onFilter = {
                    closeOrder()
                    actions.onFilter(it)
                },
                onSort = {
                    closeOrder()
                    actions.onSort(it)
                },
                onClose = ::closeOrder,
                modifier = motion,
            )
        }
    }
}

/** Your picture and name, and how much you've watched once AniList has said. */
@Composable
private fun Header(
    account: AniListProfile,
    content: LibraryContent,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    Row(
        Modifier.padding(start = NeoTheme.dimensions.contentStart, top = HeaderTop),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ProfileAvatar(account, AvatarSize, typography.title)
        Column {
            Text(account.name, style = typography.title, color = colors.textPrimary, maxLines = 1)
            val line =
                when (content) {
                    is LibraryContent.Ready -> statsText(content)
                    is LibraryContent.Failed -> stringResource(R.string.library_not_synced)
                    else -> stringResource(R.string.library_loading)
                }
            Text(line, style = typography.caption, color = colors.textSecondary)
        }
    }
}

@Composable
private fun statsText(ready: LibraryContent.Ready): String {
    val number = NumberFormat.getIntegerInstance()
    val shows = ready.counts.values.sum()
    val episodes = ready.profile.episodesWatched
    val days = ready.profile.daysWatched
    return stringResource(
        R.string.library_stats,
        pluralStringResource(R.plurals.library_shows, shows, number.format(shows)),
        pluralStringResource(R.plurals.library_episodes, episodes, number.format(episodes)),
        pluralStringResource(R.plurals.library_days, days, number.format(days)),
    )
}

/** One of your lists and how many shows are on it. */
@Composable
private fun ListTab(
    list: LibraryList,
    count: Int?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    NeoPill(onClick, selected, modifier.testTag(libraryListTag(list))) {
        Text(stringResource(list.nameRes), style = PillText, maxLines = 1)
        if (count != null) {
            val focused = LocalContentColor.current == colors.focusText
            val tint =
                when {
                    focused -> colors.focusTextMuted
                    selected -> colors.accentText
                    else -> colors.textTertiary
                }
            Text(count.toString(), style = NeoTheme.typography.caption, color = tint, maxLines = 1)
        }
    }
}

/** Opens [OrderPanel]. It says the filter that's on, as that hides shows. */
@Composable
private fun OrderButton(
    choice: LibraryChoice,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val filtered = choice.filter != LibraryFilter.ALL
    NeoPill(onClick, selected = filtered, modifier.testTag(LIBRARY_ORDER_TAG)) {
        Icon(NeoIcons.Filter, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(stringResource(if (filtered) choice.filter.nameRes else R.string.library_order), style = PillText, maxLines = 1)
    }
}

/** Which of the list's shows to show, and in what order. Picking one closes the panel. */
@Composable
private fun BoxScope.OrderPanel(
    choice: LibraryChoice,
    synced: String,
    active: Boolean,
    onFilter: (LibraryFilter) -> Unit,
    onSort: (LibrarySort) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier,
) {
    val title = stringResource(R.string.library_order)
    val first = remember { FocusRequester() }
    LaunchedEffect(active) { if (active) first.requestFocus() }
    SidePanel(title, active, onClose, modifier, LIBRARY_ORDER_PANEL_TAG) {
        PanelHeading(title, synced)
        LibraryFilter.entries.forEach { filter ->
            NeoOptionRow(
                stringResource(filter.nameRes),
                onClick = { onFilter(filter) },
                modifier = if (filter == choice.filter) Modifier.focusRequester(first) else Modifier,
                ticked = filter == choice.filter,
            )
        }
        PanelDivider()
        LibrarySort.entries.forEach { sort ->
            NeoOptionRow(stringResource(sort.nameRes), onClick = { onSort(sort) }, ticked = sort == choice.sort)
        }
    }
}

@Composable
private fun Shows(
    ready: LibraryContent.Ready,
    choice: LibraryChoice,
    onOpen: (Int) -> Unit,
    target: Int?,
    refocus: Int,
    onEdit: ((LibraryShow) -> Unit)?,
    onFocused: (Int) -> Unit,
) {
    val grid = rememberLazyGridState()
    // Another list, sort or filter starts at the top, not at the old scroll, which now shows the last rows.
    var shown by remember { mutableStateOf(choice) }
    LaunchedEffect(choice) {
        if (choice != shown) {
            shown = choice
            grid.scrollToItem(0)
        }
    }
    KeylineScrolling(keyline = GridRoom) {
        PosterGrid(grid) {
            itemsIndexed(ready.shows, key = { _, show -> show.id }) { index, show ->
                val requester = remember { FocusRequester() }
                if (show.id == target) LaunchedEffect(refocus) { val _ = runCatching { requester.requestFocus() } }
                LibraryPoster(
                    show = show,
                    scoreFormat = ready.profile.scoreFormat,
                    onClick = { onOpen(show.id) },
                    onLongClick = onEdit?.let { edit -> { edit(show) } },
                    modifier =
                        Modifier
                            .testTag(libraryPosterTag(index))
                            .focusRequester(requester)
                            .onFocusChanged { if (it.isFocused) onFocused(show.id) },
                )
            }
        }
    }
}

@Composable
private fun PosterGrid(
    state: LazyGridState = rememberLazyGridState(),
    scrolls: Boolean = true,
    posters: LazyGridScope.() -> Unit,
) {
    val dimensions = NeoTheme.dimensions
    val width = dimensions.cardPosterWidth * COLUMNS + ColumnGap * (COLUMNS - 1)
    LazyVerticalGrid(
        state = state,
        columns = GridCells.Fixed(COLUMNS),
        modifier =
            Modifier
                .padding(start = dimensions.contentStart - GridRoom, top = GridTop - GridRoom)
                .width(width + GridRoom * 2)
                .fillMaxHeight()
                .testTag(LIBRARY_GRID_TAG),
        horizontalArrangement = Arrangement.spacedBy(ColumnGap),
        verticalArrangement = Arrangement.spacedBy(RowGap),
        contentPadding = PaddingValues(GridRoom),
        userScrollEnabled = scrolls,
        content = posters,
    )
}

/** An empty list, or a filter that leaves nothing of one that isn't. */
@Composable
private fun Empty(
    choice: LibraryChoice,
    actions: LibraryActions,
    onShowAll: () -> Unit,
    modifier: Modifier,
) {
    if (choice.filter != LibraryFilter.ALL) {
        NeoMessage(
            NeoIcons.Filter,
            stringResource(R.string.library_no_match_title),
            stringResource(R.string.library_no_match_body),
            modifier,
        ) { NeoButton(stringResource(R.string.library_show_all), onClick = onShowAll) }
        return
    }
    val list = choice.list
    val body = stringResource(list.emptyBodyRes)
    // Watching and Planning can be filled from the rest of the app. The others come from shows already on a list.
    val fillable = list == LibraryList.WATCHING || list == LibraryList.PLANNING
    NeoMessage(
        list.emptyIcon,
        stringResource(list.emptyTitleRes),
        if (fillable || !actions.canEdit) body else stringResource(R.string.library_empty_hold, body),
        modifier,
    ) { if (fillable) NeoButton(stringResource(R.string.library_browse), onClick = actions.onBrowse) }
}

@Composable
private fun Loading() {
    val dimensions = NeoTheme.dimensions
    PosterGrid(scrolls = false) {
        items(SKELETONS) { Skeleton(dimensions.cardPosterWidth, dimensions.cardPosterHeight, radius = dimensions.radiusCard) }
    }
}

@Composable
private fun Failed(
    actions: LibraryActions,
    modifier: Modifier,
) {
    val retry = remember { FocusRequester() }
    LaunchedEffect(Unit) { val _ = runCatching { retry.requestFocus() } }
    NeoMessage(
        NeoIcons.Warning,
        stringResource(R.string.library_failed_title),
        stringResource(R.string.library_failed_body),
        modifier,
        tint = NeoTheme.colors.warning,
    ) {
        NeoButton(
            stringResource(R.string.try_again),
            onClick = actions.onRetry,
            modifier = Modifier.focusRequester(retry),
            icon = NeoIcons.Reset,
        )
    }
}

@Composable
private fun syncedText(
    syncedAt: Long,
    now: Long,
): String {
    val ago = now - syncedAt
    if (ago < 60) return stringResource(R.string.library_synced_now)
    val age = DateUtils.getRelativeTimeSpanString(syncedAt * 1000, now * 1000, DateUtils.MINUTE_IN_MILLIS)
    return stringResource(R.string.library_synced, age.toString())
}

private val LibraryList.nameRes: Int
    get() =
        when (this) {
            LibraryList.WATCHING -> R.string.list_watching
            LibraryList.PLANNING -> R.string.list_planning
            LibraryList.COMPLETED -> R.string.list_completed
            LibraryList.PAUSED -> R.string.list_paused
            LibraryList.DROPPED -> R.string.list_dropped
            LibraryList.REWATCHING -> R.string.list_rewatching
        }

private val LibraryList.emptyIcon: ImageVector
    get() =
        when (this) {
            LibraryList.WATCHING -> NeoIcons.Play
            LibraryList.PLANNING -> NeoIcons.Add
            LibraryList.COMPLETED -> NeoIcons.Tick
            LibraryList.PAUSED -> NeoIcons.Pause
            LibraryList.DROPPED -> NeoIcons.Cross
            LibraryList.REWATCHING -> NeoIcons.Reset
        }

private val LibraryList.emptyTitleRes: Int
    get() =
        when (this) {
            LibraryList.WATCHING -> R.string.library_empty_watching_title
            LibraryList.PLANNING -> R.string.library_empty_planning_title
            LibraryList.COMPLETED -> R.string.library_empty_completed_title
            LibraryList.PAUSED -> R.string.library_empty_paused_title
            LibraryList.DROPPED -> R.string.library_empty_dropped_title
            LibraryList.REWATCHING -> R.string.library_empty_rewatching_title
        }

private val LibraryList.emptyBodyRes: Int
    get() =
        when (this) {
            LibraryList.WATCHING -> R.string.library_empty_watching_body
            LibraryList.PLANNING -> R.string.library_empty_planning_body
            LibraryList.COMPLETED -> R.string.library_empty_completed_body
            LibraryList.PAUSED -> R.string.library_empty_paused_body
            LibraryList.DROPPED -> R.string.library_empty_dropped_body
            LibraryList.REWATCHING -> R.string.library_empty_rewatching_body
        }

private val LibraryFilter.nameRes: Int
    get() =
        when (this) {
            LibraryFilter.ALL -> R.string.library_filter_all
            LibraryFilter.AIRING -> R.string.library_filter_airing
            LibraryFilter.NEW_EPISODE -> R.string.library_filter_new
        }

private val LibrarySort.nameRes: Int
    get() =
        when (this) {
            LibrarySort.LAST_WATCHED -> R.string.library_sort_last_watched
            LibrarySort.TITLE -> R.string.library_sort_title
            LibrarySort.SCORE -> R.string.library_sort_score
            LibrarySort.PROGRESS -> R.string.library_sort_progress
        }
