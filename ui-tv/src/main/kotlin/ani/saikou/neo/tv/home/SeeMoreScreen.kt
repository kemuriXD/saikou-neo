package ani.saikou.neo.tv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.LoadProblem
import ani.saikou.neo.shared.home.HomeRow
import ani.saikou.neo.shared.home.More
import ani.saikou.neo.shared.home.SeeMoreState
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.KeylineScrolling
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoButtonRow
import ani.saikou.neo.tv.ui.PreloadLogo
import ani.saikou.neo.tv.ui.RailWidth
import ani.saikou.neo.tv.ui.ReportThisButton

internal const val POSTER_SKELETON_TAG = "poster-skeleton"

internal fun posterTag(index: Int) = "poster-$index"

private const val COLUMNS = 6

// More loads once focus is within two rows of the end.
private const val LOAD_AHEAD = COLUMNS * 2

// From the design: the heading sits on the safe area, its last line ending 79 dp down, and the focused row rests at
// 96 dp, under it. Posters are 108 dp wide with 24 dp between them, so the six take 768 dp beside the sidebar.
private val HeadingHeight = 52.dp
private val GridTop = 96.dp
private val ColumnGap = 24.dp
private val RowGap = 12.dp
private val GridWidth = 768.dp

// Continue watching keeps the row's wide cards, three to a row: 3 * 196 + 2 * 24 dp, inside the safe area.
private const val WIDE_COLUMNS = 3
private val WideGridWidth = 636.dp

// Rows scrolled up pass under the heading, which keeps the backdrop behind it.
private val TitleBand = 80.dp
private val TitleFade = 12.dp
private val EyebrowGap = 2.dp

// A pink glow off the top right corner: an ellipse 700 by 460 dp, centred 190 dp in from the right and 30 dp down.
private val GlowColor = Color(0xFF8C1C4E).copy(alpha = 0.45f)
private val GlowRadiusX = 350.dp
private val GlowRadiusY = 230.dp
private val GlowInset = 190.dp
private val GlowDown = 30.dp

private val FullLine = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

// The font asks for more than the eyebrow's 16 dp line, so it holds to it.
private val TightLine = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both, LineHeightStyle.Mode.Tight)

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
 * A whole list as a grid of posters under its [title], with the show it's for as an [eyebrow] above, if any. When
 * [wide], shows are on Continue watching's cards, with how far each got. Selecting a show calls [onOpen]. Focus nearing
 * the end calls [onLoadMore]; Try again after a failed page calls [onRetry]. [filters] sit across from the title, and call
 * their keepFocus once used, so shows that load after that leave focus where it is. When nothing fits them, a button calls
 * [onClearFilters].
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
) {
    val dimensions = NeoTheme.dimensions
    val inset = dimensions.contentStart - RailWidth
    val gridWidth = if (wide) WideGridWidth else GridWidth
    val ink = NeoTheme.colors.ink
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
    val target = if (hasFocus || onFilters) null else focusedId?.takeIf { id -> items.any { it.id == id } } ?: items.firstOrNull()?.id

    Box(modifier.fillMaxSize().drawBehind { drawBackdrop(ink) }) {
        PreloadLogo(state.restingLogo)
        if (items.isEmpty() && state.more == More.Failed) {
            LoadFailed(
                state.problem,
                !onFilters,
                { startOver(onRetry) },
                Modifier.padding(start = dimensions.contentStart, top = GridTop).width(gridWidth),
            )
        } else if (items.isEmpty() && state.more == More.Done && !state.filter.isEmpty) {
            NothingMatches(
                !onFilters,
                { startOver(onClearFilters) },
                Modifier.padding(start = dimensions.contentStart, top = GridTop).width(gridWidth),
            )
        } else {
            KeylineScrolling(keyline = GridTop) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(if (wide) WIDE_COLUMNS else COLUMNS),
                    state = gridState,
                    modifier = Modifier.padding(start = RailWidth).fillMaxHeight().width(inset + gridWidth + dimensions.safeX),
                    contentPadding =
                        PaddingValues(
                            start = inset,
                            end = dimensions.safeX,
                            top = GridTop,
                            bottom = 40.dp,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(ColumnGap),
                    verticalArrangement = Arrangement.spacedBy(RowGap),
                ) {
                    if (items.isEmpty()) {
                        items(LOAD_AHEAD) {
                            val skeleton = Modifier.testTag(POSTER_SKELETON_TAG)
                            if (wide) {
                                Skeleton(dimensions.cardWideWidth, dimensions.cardWideHeight, skeleton, dimensions.radiusCard)
                            } else {
                                Skeleton(PosterSize.Small.width, PosterSize.Small.height, skeleton, dimensions.radiusCard)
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
                            PosterCard(card = card, onClick = { onOpen(card.id) }, size = PosterSize.Small, modifier = cardModifier)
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
        // The backdrop again over the top of the grid, fading out at its foot.
        Box(
            Modifier
                .fillMaxWidth()
                .height(TitleBand + TitleFade)
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawBehind {
                    drawBackdrop(ink)
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Black,
                            TitleBand / (TitleBand + TitleFade) to Color.Black,
                            1f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
        )
        // The title keeps its place whether or not an eyebrow sits above it.
        Column(
            Modifier
                .padding(start = dimensions.contentStart, top = dimensions.safeY)
                .width(gridWidth)
                .height(HeadingHeight),
            verticalArrangement = Arrangement.spacedBy(EyebrowGap, Alignment.Bottom),
        ) {
            eyebrow?.let {
                Text(text = it.uppercase(), style = Eyebrow, color = NeoTheme.colors.accentText)
            }
            Text(text = title, style = Title, color = NeoTheme.colors.paper)
        }
        filters?.let {
            Box(
                Modifier
                    .padding(start = dimensions.contentStart, top = dimensions.safeY)
                    .width(gridWidth)
                    .height(HeadingHeight)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionLeft, Key.DirectionRight -> {
                                onFilters = true
                                false
                            }

                            // The grid runs up behind the filters, so focus doesn't find the shows below them by itself.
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
                contentAlignment = Alignment.BottomEnd,
            ) { it { hasFocus = true } }
        }
    }
}

private val Title
    @Composable get() = NeoTheme.typography.headline.copy(fontSize = 28.sp, lineHeight = 34.sp, lineHeightStyle = FullLine)

private val Eyebrow
    @Composable get() =
        NeoTheme.typography.overline.copy(
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            lineHeightStyle = TightLine,
        )

/** Ink with the pink glow off the top right corner. */
private fun DrawScope.drawBackdrop(ink: Color) {
    drawRect(ink)
    val center = Offset(size.width - GlowInset.toPx(), GlowDown.toPx())
    val radius = GlowRadiusX.toPx()
    scale(scaleX = 1f, scaleY = GlowRadiusY / GlowRadiusX, pivot = center) {
        drawCircle(Brush.radialGradient(listOf(GlowColor, GlowColor.copy(alpha = 0f)), center, radius), radius, center)
    }
}

/** The first page couldn't load: what went wrong and Try again, as on Home. */
@Composable
private fun LoadFailed(
    problem: LoadProblem?,
    takeFocus: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier,
) {
    val retry = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (takeFocus) retry.requestFocus() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.see_more_failed), style = NeoTheme.typography.titleLarge, color = NeoTheme.colors.paper)
        val hint =
            when (problem) {
                LoadProblem.NO_NETWORK -> R.string.see_more_offline
                LoadProblem.RATE_LIMITED -> R.string.see_more_busy
                LoadProblem.OTHER, null -> R.string.anilist_no_answer
            }
        Text(stringResource(hint), style = NeoTheme.typography.bodyLarge, color = NeoTheme.colors.textMuted)
        NeoButtonRow(Modifier.padding(top = 10.dp)) {
            NeoButton(stringResource(R.string.try_again), onClick = onRetry, modifier = Modifier.focusRequester(retry))
            ReportThisButton(ReportCategory.OTHER)
        }
    }
}

/** No shows fit the filters: says so, with a button that clears them. */
@Composable
private fun NothingMatches(
    takeFocus: Boolean,
    onClear: () -> Unit,
    modifier: Modifier,
) {
    val clear = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (takeFocus) clear.requestFocus() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.genre_nothing_matches), style = NeoTheme.typography.titleLarge, color = NeoTheme.colors.paper)
        Text(stringResource(R.string.genre_nothing_matches_body), style = NeoTheme.typography.bodyLarge, color = NeoTheme.colors.textMuted)
        NeoButton(
            stringResource(R.string.genre_clear_filters),
            onClick = onClear,
            modifier = Modifier.padding(top = 10.dp).focusRequester(clear),
        )
    }
}

/** After the last show when a later page couldn't load. The shows already there stay. */
@Composable
private fun LoadMoreFailed(onRetry: () -> Unit) {
    Column(
        Modifier.height(NeoTheme.dimensions.cardPosterHeight).padding(start = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
    ) {
        Text(stringResource(R.string.see_more_failed_more), style = NeoTheme.typography.body, color = NeoTheme.colors.textMuted)
        NeoButton(stringResource(R.string.try_again), onClick = onRetry)
    }
}
