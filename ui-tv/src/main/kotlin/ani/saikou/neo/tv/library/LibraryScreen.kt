package ani.saikou.neo.tv.library

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.library.EditDraft
import ani.saikou.neo.shared.library.LibraryContent
import ani.saikou.neo.shared.library.LibraryFilter
import ani.saikou.neo.shared.library.LibraryList
import ani.saikou.neo.shared.library.LibraryShow
import ani.saikou.neo.shared.library.LibrarySort
import ani.saikou.neo.shared.library.LibraryState
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.details.MarkHint
import ani.saikou.neo.tv.signin.ProfileAvatar
import ani.saikou.neo.tv.signin.ProfileSignedOutScreen
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoButtonRow
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.placeholder
import ani.saikou.neo.tv.ui.rememberPulse
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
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
    val onHome: () -> Unit,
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

internal fun libraryPosterTag(index: Int) = "library-poster-$index"

internal fun libraryListTag(list: LibraryList) = "library-list-${list.name.lowercase()}"

// From the design (Figma "TV · Browse", "Library"): a 190 dp banner, the lists 96 dp in and 176 dp down, the grid 340 dp in.
private val BannerHeight = 190.dp
private val ListsStart = 96.dp
private val ListsTop = 176.dp
private val ListsWidth = 216.dp
private val ListRowHeight = 44.dp
private val ContentStart = 340.dp
private val ContentWidth = 600.dp
private const val COLUMNS = 4
private val ColumnGap = 24.dp
private val RowGap = 14.dp
private const val SKELETON_ROWS = 8

private val Sorts = LibrarySort.entries
private val Filters = LibraryFilter.entries

/**
 * Library (#676): your AniList banner and name, your lists down the left and the picked list's shows as a grid. Back
 * from a show's Details returns focus to the same poster.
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
        ProfileSignedOutScreen(onSignIn = actions.onSignIn, onHome = actions.onHome)
        return
    }
    val colors = NeoTheme.colors
    val ready = content as? LibraryContent.Ready
    // The show with focus, so Back from Details returns to it. Not saved with focus itself: after recreation it's placed again.
    var focusedId by rememberSaveable { mutableStateOf<Int?>(null) }
    var hasFocus by remember { mutableStateOf(false) }
    val listFocus = remember { FocusRequester() }
    val shows = ready?.shows.orEmpty()
    val target = focusedId?.takeIf { id -> shows.any { it.id == id } }
    LaunchedEffect(ready != null) {
        // Nothing to go back to: focus starts on the picked list.
        if (!hasFocus && target == null) {
            val _ = runCatching { listFocus.requestFocus() }
        }
    }

    var editing by remember { mutableStateOf<EditDraft?>(null) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    // Counts the panels opened, so a save or remove that finishes after its panel closed leaves a later one alone.
    var opened by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    fun close() {
        editing = null
        failed = false
    }
    var refocus by remember { mutableIntStateOf(0) }

    Box(modifier.fillMaxSize().background(colors.ink)) {
        Banner(ready?.profile?.bannerUrl)
        Header(
            account.copy(avatarUrl = ready?.profile?.avatarUrl ?: account.avatarUrl),
            ready?.profile?.episodesWatched,
            ready?.profile?.daysWatched,
        )
        Column(
            Modifier.padding(start = ListsStart, top = ListsTop).width(ListsWidth),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LibraryList.entries.forEach { list ->
                ListRow(
                    list = list,
                    count = ready?.counts?.get(list),
                    selected = list == state.choice.list,
                    onClick = { actions.onPick(list) },
                    modifier = if (list == state.choice.list) Modifier.focusRequester(listFocus) else Modifier,
                )
            }
            Text(
                text =
                    when (content) {
                        is LibraryContent.Ready -> syncedText(content.syncedAt, now())
                        is LibraryContent.Failed -> stringResource(R.string.library_not_synced)
                        else -> stringResource(R.string.library_syncing)
                    },
                style = NeoTheme.typography.caption.copy(fontSize = 12.sp, lineHeight = 17.sp),
                color = colors.textFaint,
                modifier = Modifier.padding(top = 14.dp),
            )
            if (actions.canEdit && !ready?.shows.isNullOrEmpty()) {
                MarkHint(Modifier.padding(top = 4.dp), after = stringResource(R.string.library_edit_hold_hint))
            }
        }
        Column(
            Modifier.padding(start = ContentStart, top = ListsTop).width(ContentWidth).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (content) {
                is LibraryContent.Ready -> {
                    ReadyContent(
                        state,
                        content,
                        actions,
                        target = target,
                        refocus = refocus,
                        onEdit =
                            if (actions.canEdit) {
                                { show ->
                                    editing = EditDraft(show, content.profile.scoreFormat)
                                    failed = false
                                    saving = false
                                    opened++
                                }
                            } else {
                                null
                            },
                        onFocused = { id ->
                            focusedId = id
                            hasFocus = true
                        },
                    )
                }

                is LibraryContent.Failed -> {
                    Failed(actions)
                }

                else -> {
                    Loading(state.choice.list)
                }
            }
        }
        editing?.let { draft ->
            EditEntryPanel(
                draft = draft,
                onDraft = { editing = it },
                malConnected = actions.malConnected,
                saving = saving,
                failed = failed,
                onSave = {
                    saving = true
                    failed = false
                    val panel = opened
                    scope.launch {
                        val done = if (draft.changed) actions.onSave(draft) else true
                        // Another panel opened since, even for the same show: that one is left be.
                        if (opened != panel) return@launch
                        saving = false
                        when {
                            // Closed with Back meanwhile, which already took focus back to the poster.
                            editing == null -> {}

                            done -> {
                                close()
                                refocus++
                            }

                            else -> {
                                failed = true
                            }
                        }
                    }
                },
                onRemove = {
                    saving = true
                    failed = false
                    val panel = opened
                    scope.launch {
                        val done = actions.onRemove(draft.show)
                        if (opened != panel) return@launch
                        saving = false
                        if (done) {
                            // Even after Back, as the show's poster is gone from the list.
                            close()
                            val _ = runCatching { listFocus.requestFocus() }
                        } else if (editing != null) {
                            failed = true
                        }
                    }
                },
                onClose = {
                    close()
                    // Back to the poster that was edited, not wherever focus falls when the panel goes.
                    refocus++
                },
            )
        }
    }
}

@Composable
private fun Banner(url: String?) {
    val colors = NeoTheme.colors
    Box(Modifier.fillMaxWidth().height(BannerHeight)) {
        if (url != null) {
            AsyncImage(url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(colors.surfaceRaised, colors.surface, colors.ink))))
        }
        // Keeps the name readable and fades the banner into the page.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to colors.ink.copy(alpha = 0.35f),
                    0.5f to colors.ink.copy(alpha = 0.6f),
                    1f to colors.ink,
                ),
            ),
        )
    }
}

@Composable
private fun Header(
    account: AniListProfile,
    episodes: Int?,
    days: Int?,
) {
    val colors = NeoTheme.colors
    Row(
        Modifier.padding(start = ListsStart, top = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).border(1.5.dp, colors.outline, CircleShape), contentAlignment = Alignment.Center) {
            if (account.avatarUrl != null) {
                ProfileAvatar(account, 48.dp, NeoTheme.typography.rowTitle)
            } else {
                Icon(NeoIcons.Profile, contentDescription = null, tint = colors.paper, modifier = Modifier.size(24.dp))
            }
        }
        Column {
            Text(account.name, style = NeoTheme.typography.rowTitle, color = colors.paper, maxLines = 1)
            if (episodes != null && days != null) {
                val number = NumberFormat.getIntegerInstance()
                Text(
                    stringResource(
                        R.string.library_stats,
                        pluralStringResource(R.plurals.library_episodes, episodes, number.format(episodes)),
                        pluralStringResource(R.plurals.library_days, days, number.format(days)),
                    ),
                    style = NeoTheme.typography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = colors.textMuted,
                )
            }
        }
    }
}

@Composable
private fun ListRow(
    list: LibraryList,
    count: Int?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(ListRowHeight).testTag(libraryListTag(list)),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = if (selected) colors.fillTonal else Color.Transparent,
                contentColor = if (selected) colors.paper else colors.textMuted,
                focusedContainerColor = colors.focus,
                focusedContentColor = colors.onFocus,
                pressedContainerColor = colors.focus,
                pressedContentColor = colors.onFocus,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = Glow(Color.White.copy(alpha = 0.32f), NeoTheme.dimensions.glowFocus)),
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(16.dp), contentAlignment = Alignment.CenterStart) {
                if (selected) Box(Modifier.size(10.dp).background(LocalContentColor.current, CircleShape))
            }
            Text(
                stringResource(list.nameRes),
                style = NeoTheme.typography.label.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            Text(
                count?.toString() ?: stringResource(R.string.library_count_unknown),
                style = NeoTheme.typography.caption.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ReadyContent(
    state: LibraryState,
    ready: LibraryContent.Ready,
    actions: LibraryActions,
    target: Int?,
    refocus: Int,
    onEdit: ((LibraryShow) -> Unit)?,
    onFocused: (Int) -> Unit,
) {
    val colors = NeoTheme.colors
    Row(Modifier.width(572.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(state.choice.list.nameRes), style = Heading, color = colors.paper)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Filters.forEach { filter ->
                FilterChip(stringResource(filter.nameRes), filter == state.choice.filter) { actions.onFilter(filter) }
            }
            SortButton(state.choice.sort) { actions.onSort(Sorts[(state.choice.sort.ordinal + 1) % Sorts.size]) }
        }
    }
    if (ready.shows.isEmpty()) {
        Empty(state, actions)
        return
    }
    val grid = rememberLazyGridState()
    // A new sort or filter starts at the top, not at the old scroll, which now shows the last rows.
    val order = state.choice.sort to state.choice.filter
    var shownOrder by remember { mutableStateOf(order) }
    LaunchedEffect(order) {
        if (order != shownOrder) {
            shownOrder = order
            grid.scrollToItem(0)
        }
    }
    LazyVerticalGrid(
        state = grid,
        columns = GridCells.Fixed(COLUMNS),
        modifier = Modifier.width(520.dp).fillMaxHeight().testTag(LIBRARY_GRID_TAG),
        horizontalArrangement = Arrangement.spacedBy(ColumnGap),
        verticalArrangement = Arrangement.spacedBy(RowGap),
        contentPadding =
            androidx.compose.foundation.layout
                .PaddingValues(top = 8.dp, bottom = 40.dp),
    ) {
        itemsIndexed(ready.shows, key = { _, show -> show.id }) { index, show ->
            val requester = remember { FocusRequester() }
            if (show.id == target) LaunchedEffect(refocus) { val _ = runCatching { requester.requestFocus() } }
            LibraryPoster(
                show = show,
                scoreFormat = ready.profile.scoreFormat,
                onClick = { actions.onOpen(show.id) },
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

@Composable
private fun FilterChip(
    text: String,
    on: Boolean,
    onClick: () -> Unit,
) {
    Pill(onClick, selected = on) { contentColor ->
        if (on) Icon(NeoIcons.Tick, contentDescription = null, tint = contentColor, modifier = Modifier.size(12.dp))
        Text(text, style = ChipText.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1)
    }
}

@Composable
private fun SortButton(
    sort: LibrarySort,
    onClick: () -> Unit,
) {
    Pill(onClick, selected = true) {
        Text(stringResource(R.string.library_sort, stringResource(sort.nameRes)), style = ChipText, maxLines = 1)
    }
}

/** A chip or the sort button: a tonal pill when [selected], an outline when not, paper on focus. */
@Composable
private fun Pill(
    onClick: () -> Unit,
    selected: Boolean,
    content: @Composable androidx.compose.foundation.layout.RowScope.(Color) -> Unit,
) {
    val colors = NeoTheme.colors
    Surface(
        onClick = onClick,
        modifier = Modifier.height(32.dp),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        border =
            ClickableSurfaceDefaults.border(
                border =
                    androidx.tv.material3.Border(
                        androidx.compose.foundation.BorderStroke(if (selected) 0.dp else 1.5.dp, colors.line),
                    ),
            ),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = if (selected) colors.fillTonal else Color.Transparent,
                contentColor = if (selected) colors.paper else colors.textMuted,
                focusedContainerColor = colors.focus,
                focusedContentColor = colors.onFocus,
                pressedContainerColor = colors.focus,
                pressedContentColor = colors.onFocus,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Row(
            Modifier.fillMaxHeight().padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { content(if (selected) colors.paper else colors.textMuted) }
    }
}

@Composable
private fun Empty(
    state: LibraryState,
    actions: LibraryActions,
) {
    val colors = NeoTheme.colors
    // A filter that leaves nothing isn't an empty list.
    val filtered = state.choice.filter != LibraryFilter.ALL
    Column(Modifier.padding(top = 24.dp).width(520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(if (filtered) R.string.library_no_match_title else state.choice.list.emptyTitleRes),
            style = NeoTheme.typography.headline.copy(fontSize = 26.sp, lineHeight = 32.sp),
            color = colors.paper,
        )
        Text(
            stringResource(if (filtered) R.string.library_no_match_body else state.choice.list.emptyBodyRes),
            style = NeoTheme.typography.bodyLarge,
            color = colors.textMuted,
        )
        if (!filtered) {
            val browse = remember { FocusRequester() }
            NeoButtonRow(Modifier.padding(top = 6.dp)) {
                NeoButton(stringResource(R.string.library_browse), onClick = actions.onBrowse, modifier = Modifier.focusRequester(browse))
            }
        }
    }
}

@Composable
private fun Loading(list: LibraryList) {
    val colors = NeoTheme.colors
    val pulse = rememberPulse()
    Row(Modifier.width(572.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(list.nameRes), style = Heading, color = colors.paper)
        Text(stringResource(R.string.library_loading), style = ChipText, color = colors.textMuted)
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(COLUMNS),
        modifier = Modifier.width(520.dp).fillMaxHeight(),
        horizontalArrangement = Arrangement.spacedBy(ColumnGap),
        verticalArrangement = Arrangement.spacedBy(RowGap),
        userScrollEnabled = false,
    ) {
        items(SKELETON_ROWS) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(112.dp, 168.dp).placeholder(colors.surfaceRaised, RoundedCornerShape(10.dp), pulse))
                Box(Modifier.size(96.dp, 8.dp).placeholder(colors.surfaceRaised, CircleShape, pulse))
            }
        }
    }
}

@Composable
private fun Failed(actions: LibraryActions) {
    val colors = NeoTheme.colors
    val retry = remember { FocusRequester() }
    LaunchedEffect(Unit) { val _ = runCatching { retry.requestFocus() } }
    Column(Modifier.padding(top = 70.dp).width(520.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(R.string.library_failed_title),
            style = NeoTheme.typography.headline.copy(fontSize = 26.sp, lineHeight = 32.sp),
            color = colors.paper,
        )
        Text(stringResource(R.string.library_failed_body), style = NeoTheme.typography.bodyLarge, color = colors.textMuted)
        NeoButtonRow(Modifier.padding(top = 6.dp)) {
            NeoButton(stringResource(R.string.try_again), onClick = actions.onRetry, modifier = Modifier.focusRequester(retry))
            NeoButton(stringResource(R.string.profile_signed_out_home), onClick = actions.onHome)
        }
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

private val Heading
    @Composable get() = NeoTheme.typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp)

private val ChipText
    @Composable get() = NeoTheme.typography.label.copy(fontSize = 13.sp, lineHeight = 16.sp)

private val LibraryList.nameRes: Int
    get() =
        when (this) {
            LibraryList.WATCHING -> R.string.profile_list_watching
            LibraryList.PLANNING -> R.string.profile_list_planning
            LibraryList.COMPLETED -> R.string.profile_list_completed
            LibraryList.PAUSED -> R.string.profile_list_paused
            LibraryList.DROPPED -> R.string.profile_list_dropped
        }

private val LibraryList.emptyTitleRes: Int
    get() =
        when (this) {
            LibraryList.WATCHING -> R.string.library_empty_watching_title
            LibraryList.PLANNING -> R.string.library_empty_planning_title
            LibraryList.COMPLETED -> R.string.library_empty_completed_title
            LibraryList.PAUSED -> R.string.library_empty_paused_title
            LibraryList.DROPPED -> R.string.library_empty_dropped_title
        }

private val LibraryList.emptyBodyRes: Int
    get() =
        when (this) {
            LibraryList.WATCHING -> R.string.library_empty_watching_body
            LibraryList.PLANNING -> R.string.library_empty_planning_body
            LibraryList.COMPLETED -> R.string.library_empty_completed_body
            LibraryList.PAUSED -> R.string.library_empty_paused_body
            LibraryList.DROPPED -> R.string.library_empty_dropped_body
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
