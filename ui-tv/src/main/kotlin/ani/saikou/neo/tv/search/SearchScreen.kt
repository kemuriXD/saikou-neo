package ani.saikou.neo.tv.search

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selectableGroup
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.LoadProblem
import ani.saikou.neo.shared.catalogue.SearchFilter
import ani.saikou.neo.shared.home.RestedShow
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.shared.search.SearchGenre
import ani.saikou.neo.shared.search.SearchResults
import ani.saikou.neo.shared.search.SearchState
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.details.PosterRowSection
import ani.saikou.neo.tv.home.AmbientBackdrop
import ani.saikou.neo.tv.home.Skeleton
import ani.saikou.neo.tv.home.displayTitle
import ani.saikou.neo.tv.home.formatName
import ani.saikou.neo.tv.theme.KeylineScrolling
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.theme.WindowScrolling
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoMessage
import ani.saikou.neo.tv.ui.NeoPill
import ani.saikou.neo.tv.ui.PillText
import ani.saikou.neo.tv.ui.RememberFocus
import ani.saikou.neo.tv.ui.ReportThisButton
import ani.saikou.neo.tv.ui.ShowMeta
import ani.saikou.neo.tv.ui.ShowTitle
import ani.saikou.neo.tv.ui.focusLift
import ani.saikou.neo.tv.ui.outToTheScreenEdge
import ani.saikou.neo.tv.ui.popularArt
import ani.saikou.neo.tv.ui.remembersFocus
import coil3.compose.AsyncImage

internal const val SUGGESTION_TAG = "suggestion"
internal const val BEST_MATCH_TAG = "best-match"
internal const val BEST_MATCH_LOGO_TAG = "best-match-logo"

internal fun genreTag(genre: SearchGenre) = "genre-${genre.name}"

internal fun genrePillTag(genre: SearchGenre) = "genre-pill-${genre.name}"

internal fun filterTag(filter: SearchFilter) = "filter-${filter.name}"

internal fun recentTag(index: Int) = "recent-$index"

// From the design: 278 dp of keys beside the sidebar, and what they find from 414 dp to the safe area.
private val KeysTop = 35.dp
private val KeysWidth = 278.dp
private val FindingsStart = 414.dp
private val FindingsWidth = 498.dp
private val FindingsTop = 45.dp
private val FiltersGap = 14.dp

// Room round what's found for a focused card to grow and glow.
private val FocusRoom = 16.dp
private val SectionGap = 20.dp
private val HeadingGap = 8.dp
private val PillGap = 8.dp

private const val BEST_SCALE = 1.02f
private val BestHeight = 160.dp
private val BestShape = RoundedCornerShape(18.dp)
private val BestInset = 22.dp
private val BestLogo = DpSize(260.dp, 46.dp)
private const val BEST_LOGO_WAIT_MILLIS = 2_000L

// How much of the best match's picture its words are on, and how dark it is there.
private const val BEST_SCRIM_END = 0.72f
private const val BEST_SCRIM = 0.88f

private val TileWidth = 158.dp
private val TileHeight = 88.dp
private val TileGap = 12.dp
private val TilePadding = 14.dp
private const val TILE_COLUMNS = 3
private const val TILE_SCRIM = 0.75f
private val HintWidth = 440.dp
private val TroubleTop = 121.dp

// Under the posters, their two lines.
private val PosterLines = 56.dp
private const val LOADING_POSTERS = 4

// With nothing found, as many genres as fit on one line.
private const val GENRES_WITHOUT_RESULTS = 5

// The genres with a tile. Discover has two more.
private val tileGenres = SearchGenre.entries - SearchGenre.MYSTERY - SearchGenre.SLICE_OF_LIFE

internal val genreLabels =
    mapOf(
        SearchGenre.ACTION to R.string.genre_action,
        SearchGenre.COMEDY to R.string.genre_comedy,
        SearchGenre.FANTASY to R.string.genre_fantasy,
        SearchGenre.ROMANCE to R.string.genre_romance,
        SearchGenre.SCI_FI to R.string.genre_sci_fi,
        SearchGenre.SLICE_OF_LIFE to R.string.genre_slice_of_life,
        SearchGenre.MYSTERY to R.string.genre_mystery,
        SearchGenre.MUSIC to R.string.genre_music,
    )

private val filterLabels =
    mapOf(
        SearchFilter.ALL to R.string.search_filter_all,
        SearchFilter.TV to R.string.search_filter_tv,
        SearchFilter.MOVIES to R.string.search_filter_movies,
        SearchFilter.AIRING to R.string.search_filter_airing,
    )

// What a tile shows until its picture is in, or without one: a gradient from its top left corner to its bottom right.
private val genreFills =
    mapOf(
        SearchGenre.ACTION to listOf(Color(0xFF9C2F1E), Color(0xFFF28C28)),
        SearchGenre.COMEDY to listOf(Color(0xFF0E5E6F), Color(0xFFE9C46A)),
        SearchGenre.FANTASY to listOf(Color(0xFF2B3A67), Color(0xFF9FB4FF)),
        SearchGenre.ROMANCE to listOf(Color(0xFF8C1C4E), Color(0xFFF2B5D4)),
        SearchGenre.SCI_FI to listOf(Color(0xFF10102E), Color(0xFF6C5CE7)),
        SearchGenre.MUSIC to listOf(Color(0xFF3B1F5B), Color(0xFFE07AC0)),
    )

/**
 * Search with the remote: a field for the TV's own keyboard over keys of our own down the left, and what they find on the right, the best match first and the
 * rest in a row. Before you type there are recent searches, genres and what's popular. When nothing matches there's the
 * show you may have meant, and genres again. Choosing a recent search calls [onRecent], and its best match gets focus
 * once it's in. So does trying again after a search that failed.
 */
@Composable
fun SearchScreen(
    state: SearchState,
    onText: (text: String) -> Unit,
    onSearch: () -> Unit,
    onType: (key: Char) -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (animeId: Int) -> Unit,
    onGenre: (genre: SearchGenre) -> Unit,
    onFilter: (filter: SearchFilter) -> Unit,
    onRecent: (query: String) -> Unit,
    modifier: Modifier = Modifier,
) = RememberFocus { focus ->
    val keys = remember { FocusRequester() }
    val answer = remember { FocusRequester() }
    val field = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.restoreOr { field.requestFocus() } }
    // Set by a button that goes once it's pressed, and by a keyboard's Search key. Focus waits on the field and then goes
    // to what the search finds, unless the remote is used first.
    var follows by remember { mutableStateOf(false) }
    val follow = {
        field.requestFocus()
        follows = true
    }
    val searchFromField = {
        follows = true
        onSearch()
    }
    var inField by remember { mutableStateOf(false) }
    val passing = remember { PassingKeys() }
    val keyboard = remember { ConnectedKeyboard() }
    val results = state.results
    LaunchedEffect(results, state.query, follows) {
        if (!follows || results == SearchResults.Loading || results == SearchResults.Idle) return@LaunchedEffect
        // What an earlier query found stays up while this one loads.
        if (results is SearchResults.Found && results.query != state.query.trim()) return@LaunchedEffect
        withFrameNanos {}
        val _ = runCatching { answer.requestFocus() }
        // Last, as it starts this effect again.
        follows = false
    }
    val best = state.best?.takeIf { results is SearchResults.Found && results.items.firstOrNull()?.id == it.card.id }

    Box(
        modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.type == KeyEventType.KeyDown) follows = false
            keyboard.take(event, inField, onType, onDelete, searchFromField)
        },
    ) {
        AmbientBackdrop(best?.backdrop ?: popularArt())
        SearchKeys(
            first = keys,
            up = field,
            onType = onType,
            onDelete = onDelete,
            onClear = onClear,
            passing = passing,
            modifier = Modifier.padding(start = NeoTheme.dimensions.contentStart, top = KeysTop).width(KeysWidth),
        ) {
            SearchField(
                state.query,
                onText = onText,
                onSearch = searchFromField,
                onNoKeyboard = { keys.requestFocus() },
                modifier =
                    Modifier
                        .focusRequester(field)
                        .onFocusChanged { inField = it.isFocused }
                        // Otherwise it would be the key under the cursor.
                        .focusProperties { down = keys }
                        .sideways(passing),
            )
        }
        when (results) {
            SearchResults.Idle -> {
                BeforeTyping(
                    state,
                    onRecent = {
                        follow()
                        onRecent(it)
                    },
                    onGenre,
                    onOpen,
                )
            }

            is SearchResults.Failed -> {
                SearchTrouble(
                    results.problem,
                    first = answer,
                    onRetry = {
                        follow()
                        onRetry()
                    },
                    modifier = Modifier.padding(start = FindingsStart, top = TroubleTop),
                )
            }

            is SearchResults.Found, SearchResults.Loading -> {
                Findings(results as? SearchResults.Found, state.filter, best, answer, onFilter, onGenre, onOpen)
            }
        }
    }
}

/** Left and Right leave the field as they do a key. The TV's keyboard takes them itself while it's open. */
@Composable
private fun Modifier.sideways(keys: PassingKeys): Modifier {
    val focus = LocalFocusManager.current
    return onPreviewKeyEvent { event ->
        val to =
            when (event.key) {
                Key.DirectionLeft -> FocusDirection.Left
                Key.DirectionRight -> FocusDirection.Right
                else -> return@onPreviewKeyEvent false
            }
        if (event.type == KeyEventType.KeyDown) keys.pass { focus.moveFocus(to) }
        true
    }
}

/** A keyboard plugged in or paired with the TV. What's typed on it goes to the search from anywhere on the screen. */
private class ConnectedKeyboard {
    // Enter also presses what has focus, as some remotes send it for OK. It searches only straight after typing.
    private var typed = false

    /** Acts on [event] and returns true, or leaves it to what has focus. The field, when [inField], types for itself. */
    fun take(
        event: KeyEvent,
        inField: Boolean,
        onType: (key: Char) -> Unit,
        onDelete: () -> Unit,
        onSearch: () -> Unit,
    ): Boolean {
        val native = event.nativeKeyEvent
        val letter = native.unicodeChar.toChar().takeIf { native.unicodeChar in 1..Char.MAX_VALUE.code && !it.isISOControl() }
        val down = event.type == KeyEventType.KeyDown
        val enter = event.key == Key.Enter || event.key == Key.NumPadEnter
        return when {
            event.key == Key.Search || (enter && typed) -> {
                if (!down) {
                    typed = false
                    onSearch()
                }
                true
            }

            letter != null && !native.isCtrlPressed && !native.isAltPressed -> {
                typed = true
                if (down && !inField) onType(letter)
                !inField
            }

            event.key == Key.Backspace -> {
                typed = true
                if (down && !inField) onDelete()
                !inField
            }

            else -> {
                if (down) typed = false
                false
            }
        }
    }
}

/** Recent searches, the genres with a picture each, and what's popular right now. */
@Composable
private fun BeforeTyping(
    state: SearchState,
    onRecent: (query: String) -> Unit,
    onGenre: (genre: SearchGenre) -> Unit,
    onOpen: (animeId: Int) -> Unit,
) = WindowScrolling(leading = 48.dp, trailing = PosterLines) {
    // In a box of its own, so the page it scrolls never lies over the keys. Focus coming back to a key would go to it.
    Box(Modifier.padding(start = FindingsStart - FocusRoom)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = FocusRoom, top = FindingsTop),
        ) {
            if (state.recent.isNotEmpty()) {
                Heading(stringResource(R.string.search_recent))
                // As many as fit on one line, the newest first.
                FlowRow(
                    Modifier.padding(top = HeadingGap).width(FindingsWidth),
                    horizontalArrangement = Arrangement.spacedBy(PillGap),
                    maxLines = 1,
                ) {
                    state.recent.forEachIndexed { index, search ->
                        NeoPill(
                            onClick = { onRecent(search) },
                            selected = false,
                            modifier = Modifier.testTag(recentTag(index)),
                        ) {
                            Icon(NeoIcons.Waiting, contentDescription = null, modifier = Modifier.size(15.dp))
                            Text(search, style = PillText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Spacer(Modifier.height(SectionGap + HeadingGap))
            }
            Heading(stringResource(R.string.search_genres))
            Column(Modifier.padding(top = HeadingGap), verticalArrangement = Arrangement.spacedBy(TileGap)) {
                tileGenres.chunked(TILE_COLUMNS).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                        row.forEach { genre -> GenreTile(genre, state.genreArt[genre]) { onGenre(genre) } }
                    }
                }
            }
            if (state.popular.isNotEmpty()) {
                Heading(stringResource(R.string.search_popular), Modifier.padding(top = SectionGap + HeadingGap))
                Posters(state.popular, "popular", onOpen)
                Spacer(Modifier.height(NeoTheme.dimensions.safeY))
            }
        }
    }
}

/** The filters, then what a search found. [found] is null while the first search loads. */
@Composable
private fun Findings(
    found: SearchResults.Found?,
    filter: SearchFilter,
    best: RestedShow?,
    first: FocusRequester,
    onFilter: (filter: SearchFilter) -> Unit,
    onGenre: (genre: SearchGenre) -> Unit,
    onOpen: (animeId: Int) -> Unit,
) = Column(Modifier.padding(start = FindingsStart, top = FindingsTop)) {
    val nothing = found != null && found.items.isEmpty()
    // Finding nothing at all is no use narrowing, but a filter that found nothing can be changed back. They're in one
    // place for every state, so a filter keeps focus when its results come in.
    if (!nothing || filter != SearchFilter.ALL) {
        Filters(filter, onFilter)
        Spacer(Modifier.height(FiltersGap))
    }
    when {
        found == null -> {
            LoadingFindings()
        }

        // The filter left nothing, so the query needs no fixing.
        nothing && filter != SearchFilter.ALL -> {
            Headline(
                stringResource(R.string.search_nothing_filtered, found.query, stringResource(filterLabels.getValue(filter))),
                stringResource(R.string.search_nothing_filtered_hint),
            )
        }

        nothing -> {
            NothingFound(found, first, onGenre, onOpen)
        }

        else -> {
            val card = found.items.first()
            BestMatch(
                best ?: RestedShow(card),
                onClick = { onOpen(card.id) },
                modifier = Modifier.focusRequester(first).remembersFocus("result-${card.id}"),
            )
            if (found.items.size > 1) {
                Heading(stringResource(R.string.search_more), Modifier.padding(top = SectionGap))
                Posters(found.items.drop(1), "result", onOpen)
            }
        }
    }
}

@Composable
private fun LoadingFindings() {
    val dimensions = NeoTheme.dimensions
    Skeleton(FindingsWidth, BestHeight, radius = 18.dp)
    Row(
        Modifier.padding(top = SectionGap + HeadingGap + FocusRoom + 16.dp).outToTheScreenEdge(0.dp),
        horizontalArrangement = Arrangement.spacedBy(dimensions.cardPosterGap),
    ) {
        repeat(LOADING_POSTERS) { Skeleton(dimensions.cardPosterWidth, dimensions.cardPosterHeight, radius = dimensions.radiusCard) }
    }
}

/** A row of posters that runs off the right of the screen. */
@Composable
private fun Posters(
    cards: List<AnimeCard>,
    focusKey: String,
    onOpen: (animeId: Int) -> Unit,
) = KeylineScrolling(keyline = FocusRoom) {
    // A list of its own for each search, so the next one starts from its first poster.
    key(cards.first().id) {
        // The row leaves room above its posters for the focused one, which takes the place of the heading's gap.
        PosterRowSection(cards, onOpen, focusKey = focusKey, inset = FocusRoom, modifier = Modifier.pulledUp(FocusRoom - HeadingGap))
    }
}

/** What matches best, on its own picture with its logo, as it's most often the one wanted. */
@Composable
private fun BestMatch(
    show: RestedShow,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val dimensions = NeoTheme.dimensions
    val title = show.card.displayTitle()
    Card(
        onClick = onClick,
        modifier = modifier.testTag(BEST_MATCH_TAG).size(FindingsWidth, BestHeight),
        shape = CardDefaults.shape(BestShape),
        colors =
            CardDefaults.colors(
                containerColor = colors.bgHigh,
                focusedContainerColor = colors.bgHigh,
                pressedContainerColor = colors.bgHigh,
            ),
        scale = CardDefaults.scale(focusedScale = BEST_SCALE),
        border = CardDefaults.border(focusedBorder = Border(BorderStroke(dimensions.focusRing, colors.focusFill), shape = BestShape)),
        glow = CardDefaults.glow(focusedGlow = focusLift()),
    ) {
        Box(Modifier.fillMaxSize()) {
            AsyncImage(
                model = show.backdrop,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = BiasAlignment(0f, -0.4f),
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier.fillMaxSize().background(
                    Brush.horizontalGradient(
                        0f to colors.bgBase.copy(alpha = BEST_SCRIM),
                        BEST_SCRIM_END to colors.bgBase.copy(alpha = 0f),
                    ),
                ),
            )
            Column(
                Modifier.align(Alignment.CenterStart).padding(horizontal = BestInset),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(stringResource(R.string.search_best), style = typography.captionStrong, color = colors.accentText)
                ShowTitle(
                    title = title,
                    logo = show.logo,
                    logoTag = BEST_MATCH_LOGO_TAG,
                    waitMillis = BEST_LOGO_WAIT_MILLIS,
                    placeholder = { Spacer(Modifier.size(BestLogo)) },
                    box = BestLogo,
                ) {
                    Text(title, style = typography.headline, color = colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                ShowMeta(show.card)
            }
        }
    }
}

/** Nothing has this name: how to fix it, the show it may have meant, and genres to look through instead. */
@Composable
private fun NothingFound(
    found: SearchResults.Found,
    first: FocusRequester,
    onGenre: (genre: SearchGenre) -> Unit,
    onOpen: (animeId: Int) -> Unit,
) {
    Headline(stringResource(R.string.search_nothing, found.query), stringResource(R.string.search_nothing_hint))
    found.suggestion?.let { card ->
        Heading(stringResource(R.string.search_did_you_mean), Modifier.padding(top = SectionGap))
        PictureTile(
            picture = card.bannerImageUrl ?: card.coverImageUrl,
            onClick = { onOpen(card.id) },
            modifier =
                Modifier
                    .padding(top = HeadingGap)
                    .size(NeoTheme.dimensions.cardWideWidth, NeoTheme.dimensions.cardWideHeight)
                    .focusRequester(first)
                    .remembersFocus("result-${card.id}")
                    .testTag(SUGGESTION_TAG),
        ) {
            Text(card.displayTitle(), style = NeoTheme.typography.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(card.formatName(), card.seasonYear?.toString()).joinToString(" · "),
                style = NeoTheme.typography.caption,
                color = NeoTheme.colors.textSecondary,
                maxLines = 1,
            )
        }
    }
    Heading(stringResource(R.string.search_genres_instead), Modifier.padding(top = SectionGap + HeadingGap))
    Row(Modifier.padding(top = HeadingGap), horizontalArrangement = Arrangement.spacedBy(PillGap)) {
        tileGenres.take(GENRES_WITHOUT_RESULTS).forEachIndexed { index, genre ->
            val answers = if (index == 0 && found.suggestion == null) Modifier.focusRequester(first) else Modifier
            NeoPill(
                onClick = { onGenre(genre) },
                selected = false,
                modifier = answers.testTag(genrePillTag(genre)).remembersFocus(genrePillTag(genre)),
            ) { Text(stringResource(genreLabels.getValue(genre)), style = PillText, maxLines = 1) }
        }
    }
}

@Composable
private fun SearchTrouble(
    problem: LoadProblem,
    first: FocusRequester,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val warning = NeoTheme.colors.warning
    val (icon, title, body) =
        when (problem) {
            LoadProblem.NO_NETWORK -> Triple(NeoIcons.WifiOff, R.string.home_offline_title, R.string.search_offline_hint)
            LoadProblem.RATE_LIMITED -> Triple(NeoIcons.Waiting, R.string.search_busy, R.string.search_busy_hint)
            LoadProblem.OTHER -> Triple(NeoIcons.Warning, R.string.search_failed, R.string.anilist_no_answer)
        }
    NeoMessage(icon, stringResource(title), stringResource(body), modifier, tint = warning) {
        NeoButton(stringResource(R.string.try_again), onClick = onRetry, icon = NeoIcons.Reset, modifier = Modifier.focusRequester(first))
        // A report can't be sent offline, and there's nothing to report.
        if (problem != LoadProblem.NO_NETWORK) ReportThisButton(ReportCategory.OTHER)
    }
}

/** All, TV, Movies and Airing now, with a line round the one chosen. */
@Composable
private fun Filters(
    chosen: SearchFilter,
    onFilter: (filter: SearchFilter) -> Unit,
) {
    val pills = remember { SearchFilter.entries.associateWith { FocusRequester() } }
    Row(
        Modifier
            .focusProperties {
                // Up from the results lands on the chosen filter, not the one nearest.
                onEnter = {
                    if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) {
                        pills.getValue(chosen).requestFocus()
                    }
                }
            }.focusGroup()
            .semantics { selectableGroup() },
        horizontalArrangement = Arrangement.spacedBy(PillGap),
    ) {
        SearchFilter.entries.forEach { filter ->
            NeoPill(
                onClick = { onFilter(filter) },
                selected = filter == chosen,
                modifier =
                    Modifier
                        .testTag(filterTag(filter))
                        .semantics { selected = filter == chosen }
                        .focusRequester(pills.getValue(filter)),
            ) { Text(stringResource(filterLabels.getValue(filter)), style = PillText, maxLines = 1) }
        }
    }
}

@Composable
private fun GenreTile(
    genre: SearchGenre,
    picture: String?,
    onClick: () -> Unit,
) = PictureTile(
    picture = picture,
    onClick = onClick,
    fill = Brush.linearGradient(genreFills.getValue(genre)),
    modifier = Modifier.size(TileWidth, TileHeight).remembersFocus(genreTag(genre)).testTag(genreTag(genre)),
) { Text(stringResource(genreLabels.getValue(genre)), style = NeoTheme.typography.labelLarge, maxLines = 1) }

/** A wide picture with words along its foot. [fill] shows until the picture is in, or without one. */
@Composable
private fun PictureTile(
    picture: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fill: Brush = SolidColor(NeoTheme.colors.bgHigh),
    words: @Composable ColumnScope.() -> Unit,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    val shape = RoundedCornerShape(dimensions.radiusCard)
    Card(
        onClick = onClick,
        modifier = modifier,
        shape = CardDefaults.shape(shape),
        colors =
            CardDefaults.colors(
                contentColor = colors.textPrimary,
                focusedContentColor = colors.textPrimary,
                pressedContentColor = colors.textPrimary,
            ),
        scale = CardDefaults.scale(focusedScale = dimensions.focusScale),
        border = CardDefaults.border(focusedBorder = Border(BorderStroke(dimensions.focusRing, colors.focusFill), shape = shape)),
        glow = CardDefaults.glow(focusedGlow = focusLift()),
    ) {
        Box(Modifier.fillMaxSize().background(fill)) {
            AsyncImage(picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0.3f to colors.bgBase.copy(alpha = 0f), 1f to colors.bgBase.copy(alpha = TILE_SCRIM)),
                ),
            )
            Column(Modifier.align(Alignment.BottomStart).padding(horizontal = TilePadding, vertical = 9.dp), content = words)
        }
    }
}

@Composable
private fun Headline(
    title: String,
    hint: String,
) = Column(Modifier.width(HintWidth), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Text(title, style = NeoTheme.typography.headline, color = NeoTheme.colors.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
    Text(hint, style = NeoTheme.typography.body.copy(fontSize = 19.sp, lineHeight = 26.sp), color = NeoTheme.colors.textSecondary)
}

@Composable
private fun Heading(
    text: String,
    modifier: Modifier = Modifier,
) = Text(text, modifier, style = NeoTheme.typography.rowTitle, color = NeoTheme.colors.textPrimary, maxLines = 1)

/** Drawn [by] further up, with what follows coming up as far. It may run past the bottom of the screen, never squeezed. */
private fun Modifier.pulledUp(by: Dp): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints.copy(maxHeight = Constraints.Infinity))
        val up = by.roundToPx()
        layout(placeable.width, constraints.constrainHeight(placeable.height - up)) { placeable.place(0, -up) }
    }
