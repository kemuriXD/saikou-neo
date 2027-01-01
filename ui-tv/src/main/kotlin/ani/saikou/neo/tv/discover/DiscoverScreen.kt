package ani.saikou.neo.tv.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.discover.DiscoverRow
import ani.saikou.neo.shared.discover.DiscoverState
import ani.saikou.neo.shared.home.RowState
import ani.saikou.neo.shared.search.SearchGenre
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.details.PosterRowSection
import ani.saikou.neo.tv.home.BrowseArt
import ani.saikou.neo.tv.home.BrowseBackdrop
import ani.saikou.neo.tv.home.HomeOffline
import ani.saikou.neo.tv.home.Skeleton
import ani.saikou.neo.tv.search.genreLabels
import ani.saikou.neo.tv.theme.KeylineScrolling
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoPill
import ani.saikou.neo.tv.ui.RailWidth
import ani.saikou.neo.tv.ui.RememberFocus
import ani.saikou.neo.tv.ui.remembersFocus

internal const val DISCOVER_SKELETON_TAG = "discover-skeleton"

internal fun genreChipTag(genre: SearchGenre) = "discover-genre-${genre.name}"

// From the design: the title, the genres, then the rows. Each row is its heading, then its posters, which pad themselves
// 16 dp above and below for focus to grow into.
private val TitleTop = 36.dp
private val GenresTop = 84.dp
private val RowsTop = 144.dp
private val HeadingHeight = 24.dp
private val HeadingGap = 8.dp
private val PosterRoom = 16.dp

// The title and caption under a poster, so a row keeps its height once it loads.
private val PosterLines = 50.dp

// The list starts a little above its first row, so a focused poster's glow fits. Rows scrolled up go out of sight there.
private val GlowRoom = 12.dp

// Under the last row, so it comes up to the same place as the others.
private val BottomRoom = 110.dp

// Keep the whole 24 sp line, as the design spaces rows by it.
private val FullLine = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/**
 * Discover: every genre along the top, then rows of posters by theme, this season and then a few genres. Selecting a
 * poster calls [onOpen]. A genre, and the button at the end of a row, call [onSeeMore]. The art of the show in
 * [DiscoverState.rested] is behind them, and [onRest] gets the show focus is on. A row pulses while it loads and is left out if it fails or has no shows of its own.
 * When the TV is offline, Discover says so as Home does: Try again calls [onRetry], Network settings calls
 * [onNetworkSettings], and [onOfflineInView] says whether that's showing.
 */
@Composable
fun DiscoverScreen(
    state: DiscoverState,
    modifier: Modifier = Modifier,
    onOpen: (animeId: Int) -> Unit = {},
    onSeeMore: (row: DiscoverRow) -> Unit = {},
    onRetry: () -> Unit = {},
    onNetworkSettings: () -> Unit = {},
    onOfflineInView: (inView: Boolean) -> Unit = {},
    onRest: (card: AnimeCard?) -> Unit = {},
) = RememberFocus { focus ->
    if (state.offline) {
        HomeOffline(onRetry, onNetworkSettings, onOfflineInView, modifier)
        return@RememberFocus
    }
    val dimensions = NeoTheme.dimensions
    val colors = NeoTheme.colors
    val shownRows = state.rows.filterValues { it is RowState.Loading || (it is RowState.Loaded && it.items.isNotEmpty()) }
    val entries = remember(state.rows.keys) { state.rows.keys.associateWith { FocusRequester() } }
    // Focus starts on the first row that loads, or comes back to the poster it left for Details.
    val firstLoaded = shownRows.entries.firstOrNull { it.value is RowState.Loaded }?.key
    var onGenres by remember { mutableStateOf(false) }
    LaunchedEffect(firstLoaded) {
        val row = firstLoaded ?: return@LaunchedEffect
        var first = false
        focus.restoreOr { first = true }
        // Asked at once, as the remembered poster takes focus back in the first frame. The row is given a frame to show.
        if (first && !onGenres) {
            withFrameNanos {}
            entries[row]?.requestFocus()
        }
    }

    val rowInset = dimensions.contentStart - RailWidth
    Box(modifier.fillMaxSize().background(colors.bgBase)) {
        BrowseBackdrop(state.rested, BrowseArt.Discover)
        // Every row comes to rest where the first one starts. The button at the end is level with the middle of the posters.
        val posters = GlowRoom + HeadingHeight + HeadingGap
        KeylineScrolling(keyline = posters, itemSize = dimensions.cardPosterHeight) {
            LazyColumn(
                modifier = Modifier.padding(top = RowsTop - GlowRoom).fillMaxSize(),
                contentPadding = PaddingValues(start = dimensions.contentStart, top = GlowRoom, bottom = BottomRoom),
            ) {
                shownRows.forEach { (row, rowState) ->
                    item(key = row.toString()) {
                        Column(verticalArrangement = Arrangement.spacedBy(HeadingGap - PosterRoom)) {
                            Text(
                                rowTitle(row),
                                style = NeoTheme.typography.rowTitle.copy(lineHeightStyle = FullLine),
                                color = colors.textPrimary,
                            )
                            if (rowState is RowState.Loaded) {
                                KeylineScrolling(keyline = rowInset) {
                                    PosterRowSection(
                                        cards = rowState.items,
                                        onOpen = onOpen,
                                        seeMore = { onSeeMore(row) },
                                        focusKey = row.toString(),
                                        inset = rowInset,
                                        onRest = onRest,
                                        modifier = Modifier.focusRequester(entries.getValue(row)),
                                    )
                                }
                            } else {
                                SkeletonPosters()
                            }
                        }
                    }
                }
            }
        }
        Text(
            stringResource(R.string.section_discover),
            style = NeoTheme.typography.headline,
            color = colors.textPrimary,
            modifier = Modifier.padding(start = dimensions.contentStart, top = TitleTop),
        )
        Row(
            Modifier
                .padding(start = dimensions.contentStart, top = GenresTop)
                .onFocusChanged { onGenres = it.hasFocus }
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SearchGenre.entries.forEach { genre ->
                NeoPill(
                    onClick = { onSeeMore(DiscoverRow.Genre(genre)) },
                    selected = false,
                    modifier = Modifier.testTag(genreChipTag(genre)).remembersFocus(genreChipTag(genre)),
                ) { Text(stringResource(genreLabels.getValue(genre)), style = NeoTheme.typography.label, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun rowTitle(row: DiscoverRow): String =
    when (row) {
        is DiscoverRow.Season -> stringResource(R.string.discover_popular)
        is DiscoverRow.Genre -> stringResource(genreLabels.getValue(row.genre))
    }

/** Pulsing posters in a row's place while it loads, as on Home. */
@Composable
private fun SkeletonPosters() {
    val dimensions = NeoTheme.dimensions
    Row(
        modifier = Modifier.padding(top = PosterRoom, bottom = PosterRoom + PosterLines).testTag(DISCOVER_SKELETON_TAG),
        horizontalArrangement = Arrangement.spacedBy(dimensions.cardPosterGap),
    ) {
        repeat(6) { Skeleton(dimensions.cardPosterWidth, dimensions.cardPosterHeight, radius = dimensions.radiusCard) }
    }
}
