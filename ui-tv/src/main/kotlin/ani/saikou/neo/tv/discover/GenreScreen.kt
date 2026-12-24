package ani.saikou.neo.tv.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeSeason
import ani.saikou.neo.shared.catalogue.GenreFilter
import ani.saikou.neo.shared.catalogue.ShowFormat
import ani.saikou.neo.shared.home.SeeMoreState
import ani.saikou.neo.shared.search.SearchGenre
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.SeeMoreScreen
import ani.saikou.neo.tv.search.genreLabels
import ani.saikou.neo.tv.settings.Choice
import ani.saikou.neo.tv.settings.ChoicePanelGap
import ani.saikou.neo.tv.settings.ChoicePanelWidth
import ani.saikou.neo.tv.settings.PaneTitle
import ani.saikou.neo.tv.settings.SidePanel
import ani.saikou.neo.tv.settings.SlidingPanel
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoPill
import ani.saikou.neo.tv.ui.PillText

// AniList lists only a handful of shows from before this.
private const val FIRST_YEAR = 1960

private const val UNAVAILABLE_ALPHA = 0.4f

/** The years a genre can be narrowed to, newest first. Next year has only unaired anime. */
internal fun genreYears(
    thisYear: Int,
    showUnaired: Boolean,
): List<Int> = ((if (showUnaired) thisYear + 1 else thisYear) downTo FIRST_YEAR).toList()

/** One part of a [GenreFilter], with the panel it's chosen in. */
private enum class FilterPart(
    val title: Int,
    val any: Int,
) {
    SEASON(R.string.genre_season, R.string.genre_any_season),
    YEAR(R.string.genre_year, R.string.genre_any_year),
    FORMAT(R.string.genre_format, R.string.genre_any_format),
}

/** A value a part can have, by name, and the filter with it chosen. */
private class FilterChoice(
    val label: String,
    val filter: GenreFilter,
)

/**
 * All of a [genre] as a grid, with a season, a year from [years] and a format to narrow it to. Each filter opens a panel of
 * its choices, and choosing one calls [onFilter]. While AniList isn't answering, a season can't be chosen, as the backup
 * copy of the catalogue has none.
 */
@Composable
fun GenreScreen(
    genre: SearchGenre,
    state: SeeMoreState,
    years: List<Int>,
    onOpen: (animeId: Int) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onFilter: (GenreFilter) -> Unit,
    modifier: Modifier = Modifier,
    onRest: (card: AnimeCard?) -> Unit = {},
) = Box(modifier.fillMaxSize()) {
    var open by remember { mutableStateOf<FilterPart?>(null) }
    val pills = remember { FilterPart.entries.associateWith { FocusRequester() } }

    // The filter whose panel just closed, to take focus back once the panel lets it go.
    var closed by remember { mutableStateOf<FilterPart?>(null) }
    LaunchedEffect(closed) {
        closed?.let { pills.getValue(it).requestFocus() }
        closed = null
    }

    fun close() {
        closed = open
        open = null
    }

    SeeMoreScreen(
        title = stringResource(genreLabels.getValue(genre)),
        state = state,
        onOpen = onOpen,
        onLoadMore = onLoadMore,
        onRetry = onRetry,
        onRest = onRest,
        eyebrow = stringResource(R.string.genre_eyebrow),
        filters = { keepFocus ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterPart.entries.forEach { part ->
                    FilterPill(
                        label = part.chosen(state.filter) ?: stringResource(part.any),
                        selected = part.chosen(state.filter) != null,
                        // AniList can stop answering while the season's panel is open, and focus still has to come back here.
                        available =
                            part != FilterPart.SEASON || state.filter.season != null || !state.saved || open == part || closed == part,
                        onClick = {
                            keepFocus()
                            open = part
                        },
                        modifier = Modifier.focusRequester(pills.getValue(part)),
                    )
                }
            }
        },
        onClearFilters = { onFilter(GenreFilter.NONE) },
    )
    SlidingPanel(open) { part, active, motion ->
        key(part) {
            FilterPanel(
                part,
                part.choices(state.filter, years),
                state.filter,
                onChoose = {
                    close()
                    onFilter(it)
                },
                onClose = ::close,
                active = active,
                modifier = motion,
            )
        }
    }
}

/** A filter's value, or that it's open. While it isn't [available] it's dimmed and focus passes it by. */
@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    available: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    NeoPill(
        onClick = { if (available) onClick() },
        selected = selected,
        modifier =
            modifier
                .alpha(if (available) 1f else UNAVAILABLE_ALPHA)
                // It can stop being available with focus on it, which then stays until it's moved.
                .focusProperties { canFocus = available || focused }
                .onFocusChanged { focused = it.isFocused },
    ) {
        Text(label, style = PillText.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium), maxLines = 1)
    }
}

/** A filter's [choices] on the right, with focus on the current one. */
@Composable
private fun BoxScope.FilterPanel(
    part: FilterPart,
    choices: List<FilterChoice>,
    current: GenreFilter,
    onChoose: (GenreFilter) -> Unit,
    onClose: () -> Unit,
    active: Boolean,
    modifier: Modifier,
) {
    val title = stringResource(part.title)
    // It can be opened again while it slides away, by then on another choice.
    val start = remember(active) { choices.indexOfFirst { it.filter == current }.coerceAtLeast(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(active) { if (active) focus.requestFocus() }
    SidePanel(title, ChoicePanelWidth, active, onClose, modifier) {
        Text(title, style = PaneTitle, color = NeoTheme.colors.paper)
        // The years run off the screen, so only those in view are made.
        LazyColumn(
            state = rememberLazyListState(start),
            verticalArrangement = Arrangement.spacedBy(ChoicePanelGap),
        ) {
            items(choices, key = { it.label }) { choice ->
                Choice(
                    choice.label,
                    detail = null,
                    selected = choice.filter == current,
                    onClick = { onChoose(choice.filter) },
                    modifier = if (choice === choices[start]) Modifier.focusRequester(focus) else Modifier,
                )
            }
        }
    }
}

/** The name of this part's value in [filter], or null while it's open. */
@Composable
private fun FilterPart.chosen(filter: GenreFilter): String? =
    when (this) {
        FilterPart.SEASON -> filter.season?.let { stringResource(it.label) }
        FilterPart.YEAR -> filter.year?.toString()
        FilterPart.FORMAT -> filter.format?.let { stringResource(it.label) }
    }

/** Any first, then each value this part can have. */
@Composable
private fun FilterPart.choices(
    filter: GenreFilter,
    years: List<Int>,
): List<FilterChoice> {
    val any = stringResource(any)
    return when (this) {
        FilterPart.SEASON -> {
            listOf(FilterChoice(any, filter.copy(season = null))) +
                AnimeSeason.entries.map { FilterChoice(stringResource(it.label), filter.copy(season = it)) }
        }

        FilterPart.YEAR -> {
            listOf(FilterChoice(any, filter.copy(year = null))) + years.map { FilterChoice(it.toString(), filter.copy(year = it)) }
        }

        FilterPart.FORMAT -> {
            listOf(FilterChoice(any, filter.copy(format = null))) +
                formats.map { FilterChoice(stringResource(it.label), filter.copy(format = it)) }
        }
    }
}

// TV shorts are part of TV, as in Search.
private val formats = listOf(ShowFormat.TV, ShowFormat.MOVIE, ShowFormat.OVA, ShowFormat.ONA, ShowFormat.SPECIAL)

private val AnimeSeason.label: Int
    get() =
        when (this) {
            AnimeSeason.WINTER -> R.string.genre_winter
            AnimeSeason.SPRING -> R.string.genre_spring
            AnimeSeason.SUMMER -> R.string.genre_summer
            AnimeSeason.FALL -> R.string.genre_fall
        }

private val ShowFormat.label: Int
    get() =
        when (this) {
            ShowFormat.TV -> R.string.home_format_tv
            ShowFormat.TV_SHORT -> R.string.home_format_tv_short
            ShowFormat.MOVIE -> R.string.home_format_movie
            ShowFormat.OVA -> R.string.home_format_ova
            ShowFormat.ONA -> R.string.home_format_ona
            ShowFormat.SPECIAL -> R.string.home_format_special
        }
