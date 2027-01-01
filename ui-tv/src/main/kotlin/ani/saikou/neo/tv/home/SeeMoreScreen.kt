package ani.saikou.neo.tv.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.LoadProblem
import ani.saikou.neo.shared.home.HomeRow
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.home.More
import ani.saikou.neo.shared.home.SeeMoreState
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.KeylineScrolling
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoMessage
import ani.saikou.neo.tv.ui.PreloadLogo
import ani.saikou.neo.tv.ui.RailWidth
import ani.saikou.neo.tv.ui.ReportThisButton
import ani.saikou.neo.tv.ui.episodesOrYear
import ani.saikou.neo.tv.ui.popularArt

internal const val POSTER_SKELETON_TAG = "poster-skeleton"

internal fun posterTag(index: Int) = "poster-$index"

// Posters sit beside the panel about the one with focus. Continue watching has no panel, so its wide cards fill the width.
private const val COLUMNS = 4
private const val WIDE_COLUMNS = 3

// More loads once focus is within two rows of the end.
private const val LOAD_AHEAD = COLUMNS * 2

private val TitleTop = 40.dp
private val TitleTopOverFilters = 36.dp
private val EyebrowTop = 76.dp
private val FiltersTop = 84.dp
private val GridTop = 104.dp
private val GridTopUnderFilters = 144.dp
private val PanelStart = 704.dp
private val RowGap = 19.dp

// The grid starts a little above its first row, so a focused card's glow fits. Rows scrolled up go out of sight there.
private val GridRoom = 12.dp
private val MessageTop = 190.dp

/** All of a Home [row] as a grid headed by the row's name: posters, or Continue watching's own cards. */
@Composable
fun SeeMoreScreen(
    row: HomeRow,
    state: SeeMoreState,
    onOpen: (animeId: Int) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onRest: (card: AnimeCard?) -> Unit = {},
) = SeeMoreScreen(
    stringResource(rowTitles.getValue(row)),
    state,
    onOpen,
    onLoadMore,
    onRetry,
    modifier,
    onRest,
    wide = row == HomeRow.CONTINUE_WATCHING,
)

/**
 * A whole list as a grid of posters under its [title], with the show it's for as an [eyebrow] under that, if any. When
 * [wide], shows are on Continue watching's cards, with how far each got. Selecting a show calls [onOpen]. Focus nearing
 * the end calls [onLoadMore]; Try again after a failed page calls [onRetry]. [filters] sit under the title, and call
 * their keepFocus once used, so shows that load after that leave focus where it is. When nothing fits them, [nothing]
 * says so, and a button calls [onClearFilters]. While [choosing] a filter in a panel, focus stays there.
 */
@Composable
fun SeeMoreScreen(
    title: String,
    state: SeeMoreState,
    onOpen: (animeId: Int) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onRest: (card: AnimeCard?) -> Unit = {},
    eyebrow: String? = null,
    wide: Boolean = false,
    filters: (@Composable (keepFocus: () -> Unit) -> Unit)? = null,
    onClearFilters: () -> Unit = {},
    nothing: NothingFits? = null,
    choosing: Boolean = false,
) {
    val dimensions = NeoTheme.dimensions
    val inset = dimensions.contentStart - RailWidth
    val columns = if (wide) WIDE_COLUMNS else COLUMNS
    val cardWidth = if (wide) dimensions.cardWideWidth else dimensions.cardPosterWidth
    val gap = if (wide) dimensions.cardWideGap else dimensions.cardPosterGap
    val gridWidth = cardWidth * columns + gap * (columns - 1)
    val gridTop = if (filters != null) GridTopUnderFilters else GridTop
    // The show with focus, so Back from Details and recreation return to it.
    var focusedId by rememberSaveable { mutableStateOf<Int?>(null) }
    // Not saved: after recreation, focus has to be placed again.
    var hasFocus by remember { mutableStateOf(false) }
    val gridState = rememberLazyGridState()
    val items = state.items
    // A new filter starts at the top and its first show, not at the old scroll.
    var shownFilter by remember { mutableStateOf(state.filter) }
    LaunchedEffect(state.filter) {
        if (state.filter == shownFilter) return@LaunchedEffect
        shownFilter = state.filter
        focusedId = null
        gridState.scrollToItem(0)
    }

    // Once you've moved along the filters, focus stays there whatever loads.
    var onFilters by remember(state.filter) { mutableStateOf(false) }

    // The button with focus goes as the list loads again, so focus moves to its first show.
    fun startOver(load: () -> Unit) {
        focusedId = null
        hasFocus = false
        onFilters = false
        load()
    }
    val target =
        if (hasFocus || onFilters ||
            choosing
        ) {
            null
        } else {
            focusedId?.takeIf { id -> items.any { it.id == id } } ?: items.firstOrNull()?.id
        }

    Box(modifier.fillMaxSize()) {
        val noShows = items.isEmpty() && state.more != More.Loading
        AmbientBackdrop(rememberRestedArt(state.rested) ?: if (noShows) popularArt() else null)
        PreloadLogo(state.rested?.logo as? Logo.Image)
        if (items.isEmpty() && state.more == More.Failed) {
            LoadFailed(
                state.problem,
                !onFilters && !choosing,
                { startOver(onRetry) },
                Modifier.padding(start = dimensions.contentStart, top = MessageTop),
            )
        } else if (items.isEmpty() && state.more == More.Done && !state.filter.isEmpty) {
            NothingMatches(
                !onFilters && !choosing,
                nothing,
                { startOver(onClearFilters) },
                Modifier.padding(start = dimensions.contentStart, top = MessageTop),
            )
        } else {
            // The year is on the filter already, so the shows have their episodes in its place.
            val yearKnown = state.filter.year != null
            if (!wide) FocusedShowPanel(state.rested, Modifier.padding(start = PanelStart, top = gridTop), yearKnown)
            KeylineScrolling(keyline = GridRoom) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    state = gridState,
                    modifier =
                        Modifier
                            .padding(start = RailWidth, top = gridTop - GridRoom)
                            .fillMaxHeight()
                            .width(inset + gridWidth + GridRoom),
                    contentPadding =
                        PaddingValues(
                            start = inset,
                            end = GridRoom,
                            top = GridRoom,
                            bottom = 40.dp,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalArrangement = Arrangement.spacedBy(RowGap),
                ) {
                    if (items.isEmpty()) {
                        items(LOAD_AHEAD) {
                            val skeleton = Modifier.testTag(POSTER_SKELETON_TAG)
                            if (wide) {
                                Skeleton(dimensions.cardWideWidth, dimensions.cardWideHeight, skeleton, dimensions.radiusCard)
                            } else {
                                Skeleton(dimensions.cardPosterWidth, dimensions.cardPosterHeight, skeleton, dimensions.radiusCard)
                            }
                        }
                    }
                    itemsIndexed(items, key = { _, card -> card.id }) { index, card ->
                        val requester = remember { FocusRequester() }
                        if (card.id == target) LaunchedEffect(Unit) { requester.requestFocus() }
                        val cardModifier =
                            Modifier
                                .testTag(posterTag(index))
                                .focusRequester(requester)
                                .onFocusChanged {
                                    if (!it.isFocused) return@onFocusChanged
                                    focusedId = card.id
                                    onRest(card)
                                    hasFocus = true
                                    if (index >= items.size - LOAD_AHEAD) onLoadMore()
                                }
                        val watched = state.progress[card.id]?.takeIf { wide }
                        if (watched != null) {
                            ContinueCard(card, watched, onClick = { onOpen(card.id) }, modifier = cardModifier)
                        } else {
                            PosterCard(
                                card = card,
                                onClick = { onOpen(card.id) },
                                modifier = cardModifier,
                                caption =
                                    if (yearKnown) {
                                        listOfNotNull(
                                            card.formatName(),
                                            card.episodesOrYear(),
                                        ).joinToString(" · ")
                                    } else {
                                        null
                                    },
                            )
                        }
                    }
                    if (items.isNotEmpty() && state.more == More.Failed) {
                        item(span = { GridItemSpan(2) }) {
                            LoadMoreFailed(onRetry = {
                                // The button goes once the page loads again, so focus returns to the last show.
                                focusedId = items.last().id
                                hasFocus = false
                                onRetry()
                            })
                        }
                    }
                }
            }
        }
        Text(
            title,
            style = NeoTheme.typography.headline,
            color = NeoTheme.colors.textPrimary,
            modifier = Modifier.padding(start = dimensions.contentStart, top = if (filters != null) TitleTopOverFilters else TitleTop),
        )
        eyebrow?.let {
            Text(
                it,
                style = NeoTheme.typography.caption,
                color = NeoTheme.colors.accentText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = dimensions.contentStart, top = EyebrowTop).width(gridWidth),
            )
        }
        filters?.let {
            Box(
                Modifier
                    .padding(start = dimensions.contentStart, top = FiltersTop)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionLeft, Key.DirectionRight -> {
                                onFilters = true
                                false
                            }

                            // To the show that last had focus, or the first one, not the one nearest below the filter.
                            Key.DirectionDown -> {
                                val toShows = items.isNotEmpty() || state.more == More.Loading
                                if (toShows) {
                                    hasFocus = false
                                    onFilters = false
                                }
                                toShows
                            }

                            else -> {
                                false
                            }
                        }
                    },
            ) { it { hasFocus = true } }
        }
    }
}

/** The first page couldn't load: what went wrong, with Try again. */
@Composable
private fun LoadFailed(
    problem: LoadProblem?,
    takeFocus: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier,
) {
    val retry = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (takeFocus) retry.requestFocus() }
    val offline = problem == LoadProblem.NO_NETWORK
    val hint =
        when (problem) {
            LoadProblem.NO_NETWORK -> R.string.see_more_offline
            LoadProblem.RATE_LIMITED -> R.string.see_more_busy
            LoadProblem.OTHER, null -> R.string.anilist_no_answer
        }
    NeoMessage(
        if (offline) NeoIcons.WifiOff else NeoIcons.Warning,
        stringResource(R.string.see_more_failed),
        stringResource(hint),
        modifier,
        tint = NeoTheme.colors.warning,
    ) {
        NeoButton(stringResource(R.string.try_again), onRetry, Modifier.focusRequester(retry), icon = NeoIcons.Reset)
        ReportThisButton(ReportCategory.OTHER)
    }
}

/** What a list says when no shows fit its filters. */
class NothingFits(
    val title: String,
    val body: String,
)

/** No shows fit the filters: says so, with a button that clears them. */
@Composable
private fun NothingMatches(
    takeFocus: Boolean,
    nothing: NothingFits?,
    onClear: () -> Unit,
    modifier: Modifier,
) {
    val clear = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (takeFocus) clear.requestFocus() }
    NeoMessage(
        NeoIcons.Filter,
        nothing?.title ?: stringResource(R.string.genre_nothing_matches),
        nothing?.body ?: stringResource(R.string.genre_nothing_matches_body),
        modifier,
    ) {
        NeoButton(stringResource(R.string.genre_clear_filters), onClear, Modifier.focusRequester(clear), icon = NeoIcons.Cross)
    }
}

/** After the last show when a later page couldn't load. The shows already there stay. */
@Composable
private fun LoadMoreFailed(onRetry: () -> Unit) {
    Column(
        Modifier.height(NeoTheme.dimensions.cardPosterHeight).padding(start = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(stringResource(R.string.see_more_failed_more), style = NeoTheme.typography.body, color = NeoTheme.colors.textSecondary)
        NeoButton(stringResource(R.string.try_again), onClick = onRetry)
    }
}
