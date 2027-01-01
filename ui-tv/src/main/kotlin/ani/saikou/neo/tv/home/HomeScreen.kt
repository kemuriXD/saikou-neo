package ani.saikou.neo.tv.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.ListButtonState
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.home.HomeRow
import ani.saikou.neo.shared.home.HomeState
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.home.RowState
import ani.saikou.neo.shared.home.Spotlight
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.shared.library.EditDraft
import ani.saikou.neo.shared.settings.SpotlightChoice
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.KeylineScrolling
import ani.saikou.neo.tv.theme.LocalLook
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.theme.showsWhole
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.PreloadLogo
import ani.saikou.neo.tv.ui.RailWidth
import ani.saikou.neo.tv.ui.SavedSign
import ani.saikou.neo.tv.ui.StatusChip
import ani.saikou.neo.tv.ui.StatusChipButton
import ani.saikou.neo.tv.ui.StatusChipEnd
import ani.saikou.neo.tv.ui.StatusChipGap
import ani.saikou.neo.tv.ui.StatusChipTop
import ani.saikou.neo.tv.ui.YourListPanel
import ani.saikou.neo.tv.ui.logoRequest
import ani.saikou.neo.tv.ui.placeholder
import ani.saikou.neo.tv.ui.rememberPulse
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.Serializable

// The longest the first show waits to come in one go.
private const val FIRST_SHOW_WAIT_MILLIS = 5_000L

internal fun seeMoreTag(row: HomeRow) = "${row.name.lowercase()}-see-more"

// Where focus is saved as an anime id, the See more button at a row's end.
private const val SEE_MORE = -1

// Continue watching's wide cards that fit whole beside the rail: 112 + 3 * 208 + 2 * 16 = 768 of 960 dp.
private const val CONTINUE_WATCHING_ON_SCREEN = 3

internal fun homeCardTag(
    row: HomeRow,
    index: Int,
) = "${row.name.lowercase()}-card-$index"

internal val rowTitles =
    mapOf(
        HomeRow.CONTINUE_WATCHING to R.string.home_row_continue_watching,
        HomeRow.TRENDING to R.string.home_row_trending,
        HomeRow.THIS_SEASON to R.string.home_row_this_season,
        HomeRow.POPULAR to R.string.home_row_popular,
    )

// The spotlight's text starts 62 dp down, with its buttons ending at 320 dp and its bars level with their foot.
private val SpotlightTop = 62.dp
private val SpotlightBottom = 320.dp
private val SpotlightWidth = 440.dp
private val BarsTop = 317.dp
private val BarsEnd = 65.dp

// Rows scroll from the rail's edge, so a card scrolled past the keyline is cut there rather than showing under the
// rail's icons (#366). The space left still fits a focused card's glow and growth.
private val ContentStart
    @Composable get() = NeoTheme.dimensions.contentStart
private val RowInset
    @Composable get() = ContentStart - RailWidth

// In the rows, the show with focus is described at the top and its row sits right under that: heading at 206 dp, cards
// at 238. The list starts a little above so the card's glow fits, and rows scrolled up go out of sight there. With the
// spotlight up, the whole list waits further down.
private val FocusedShowTop = 42.dp
private val RowsTop = 196.dp
private val RowsPadding = 10.dp
private val RowsDrop = 142.dp

// A row is its 24 dp heading, a gap and its cards.
private val HeadingHeight = 24.dp
private val HeadingGap = 8.dp
private val CardKeyline = RowsPadding + HeadingHeight + HeadingGap
private val RowGap = 19.dp

// Enough under the last row for it to come up to the keyline too.
private val LastRowRoom = 80.dp

private val FullLine = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

private val LastCardsSaver =
    listSaver<SnapshotStateMap<HomeRow, Int>, Int>(
        save = { lastCards -> lastCards.flatMap { (row, animeId) -> listOf(row.ordinal, animeId) } },
        restore = { saved ->
            mutableStateMapOf<HomeRow, Int>().apply {
                saved.chunked(2).forEach { (row, animeId) -> put(HomeRow.entries[row], animeId) }
            }
        },
    )

/** Which anime, and where it was in its row, so focus and the spotlight survive Home being recreated. */
private data class CardKey(
    val row: HomeRow,
    val animeId: Int,
    val index: Int,
) : Serializable

/**
 * Home: a spotlight on featured shows, over rows of anime that browse left and right. Selecting a show calls [onOpen];
 * the spotlight's bars call [onPick], and the button at the end of each row calls [onSeeMore]. [onSpotlightInView] says whether the spotlight is showing, so it only moves on
 * while seen. [onRest] gets the card focus is on, or null off the cards, so resting on one can find its art.
 * Back in the rows first returns to the top; Back there leaves. When the TV is offline, Home says so instead: Try again calls [onRetry], Network settings calls [onNetworkSettings],
 * and [onOfflineInView] says whether that's showing. [onSavedInView] says whether the saved copy's sign is showing (#319). Signed in, [list] gives a show's status on your list, and picking
 * one in the list panel calls [onListChange] with it, or null to remove the show, and what its edit panel changes goes to
 * [onListSave]. Opening the panel stops the spotlight
 * moving on. [spotlightChoice] can keep the spotlight still, or leave it out so Home starts in the rows. Only the [rows]
 * picked in Settings show.
 */
@Composable
fun HomeScreen(
    state: HomeState,
    modifier: Modifier = Modifier,
    onOpen: (animeId: Int) -> Unit = {},
    onPick: (index: Int) -> Unit = {},
    onSpotlightInView: (inView: Boolean) -> Unit = {},
    onSeeMore: (row: HomeRow) -> Unit = {},
    onRest: (card: AnimeCard?) -> Unit = {},
    onRetry: () -> Unit = {},
    onNetworkSettings: () -> Unit = {},
    onOfflineInView: (inView: Boolean) -> Unit = {},
    onSavedInView: (inView: Boolean) -> Unit = {},
    list: (animeId: Int) -> ListButtonState = { ListButtonState.Hidden },
    onListChange: (animeId: Int, status: ListStatus?) -> Unit = { _, _ -> },
    onListSave: (animeId: Int, draft: EditDraft) -> Unit = { _, _ -> },
    malConnected: Boolean = false,
    privateMode: Boolean = false,
    update: String? = null,
    onOpenUpdate: () -> Unit = {},
    spotlightChoice: SpotlightChoice = SpotlightChoice.CHANGES,
    rows: Set<HomeRow> = HomeRow.entries.toSet(),
) {
    if (state.offline) {
        HomeOffline(onRetry, onNetworkSettings, onOfflineInView, modifier)
        return
    }
    // The card with focus, or null while the spotlight has it.
    var focused by rememberSaveable { mutableStateOf<CardKey?>(null) }
    // The anime each row last had focus on, so moving up and down returns to it.
    val lastCards = rememberSaveable(saver = LastCardsSaver) { mutableStateMapOf<HomeRow, Int>() }
    // Not saved: after recreation, focus has to be placed again on the saved card.
    var hasFocus by remember { mutableStateOf(false) }
    val columnState = rememberLazyListState()
    // Held here, not in the rows, so a row scrolled out of view keeps its place.
    val rowStates = HomeRow.entries.associateWith { rememberLazyListState() }
    // Each row's way in, on the card it last had.
    val rowEntries = remember { HomeRow.entries.associateWith { FocusRequester() } }
    val noSpotlight = spotlightChoice == SpotlightChoice.OFF
    val titleArtwork = LocalLook.current.titleArtwork
    val featured = remember(state.spotlight, titleArtwork) { if (titleArtwork) state.spotlight else state.spotlight?.inWords() }
    val spotlight = rememberFirstShow(featured).takeUnless { noSpotlight }
    val shownRows = state.shownRows(rows, anyIfNone = noSpotlight)
    val play = remember { FocusRequester() }
    val dots = remember { FocusRequester() }
    val listFocus = remember { FocusRequester() }
    val updateFocus = remember { FocusRequester() }
    // The show whose list panel is open.
    var listFor by remember { mutableStateOf<AnimeCard?>(null) }
    // Where focus goes when nothing has it yet: the spotlight's Play button, there even while loading, or the saved card
    // if focus was in the rows. Without a spotlight, it's the first card. Null while the saved card's row is still loading.
    val focusPlay = !noSpotlight && !hasFocus && focused == null
    val target = if (hasFocus || focusPlay) null else state.focusTarget(focused, shownRows)
    if (focusPlay) LaunchedEffect(Unit) { play.requestFocus() }
    val inRows = noSpotlight || focused != null
    val dimensions = NeoTheme.dimensions
    val shown by animateFloatAsState(
        targetValue = if (inRows) 0f else 1f,
        animationSpec = tween(dimensions.durationBackdropMillis, easing = dimensions.easeStandard),
        label = "spotlight",
    )
    val turns = spotlightChoice == SpotlightChoice.CHANGES
    DisposableEffect(inRows, turns) {
        onSpotlightInView(!inRows && turns)
        onDispose {}
    }
    DisposableEffect(Unit) { onDispose { onSpotlightInView(false) } }
    // Behind the rows, the spotlight fades out and TalkBack skips it.
    val hide =
        Modifier.graphicsLayer { alpha = shown }.then(if (inRows) Modifier.semantics { hideFromAccessibility() } else Modifier)
    // Down from the spotlight goes straight to the first row with cards, on the card it last had (#449).
    val topRow =
        shownRows
            .firstOrNull { (state.rows[it] as? RowState.Loaded)?.items?.isNotEmpty() == true }
            ?.let { rowEntries.getValue(it) }
    // Down in the rows, Back first goes back to the top, so it doesn't leave the app by accident. Back there leaves (#365).
    val scope = rememberCoroutineScope()
    BackHandler(enabled = if (noSpotlight) focused?.row.let { it != null && it != shownRows.firstOrNull() } else inRows) {
        if (noSpotlight) {
            scope.launch {
                columnState.scrollToItem(0)
                withFrameNanos {}
                topRow?.requestFocus()
            }
        } else {
            focused = null
            play.requestFocus()
            scope.launch { columnState.scrollToItem(0) }
        }
    }
    // A row that gets its cards once Home is on screen, as Continue watching does after the first sign-in, comes in above
    // the top row. The list would keep the old top row in place and leave the new one out of sight, where Down from the
    // spotlight can't reach it, so while the spotlight has focus the list goes back to its top (#597).
    LaunchedEffect(shownRows.firstOrNull()) {
        if (!inRows) columnState.scrollToItem(0)
    }
    // A row that failed after recreation can shift the restored scroll, so bring the target's row on screen first.
    LaunchedEffect(target?.row) {
        val row = target?.row ?: return@LaunchedEffect
        columnState.scrollToItem(shownRows.indexOf(row).coerceAtLeast(0))
    }
    // The row keeps its scroll by position, but the saved card can have moved, as a show you just watched goes to the
    // front of Continue watching. Off screen it isn't there to take focus, so bring it on (#723).
    LaunchedEffect(target) {
        val card = target ?: return@LaunchedEffect
        val items = (state.rows[card.row] as? RowState.Loaded)?.items ?: return@LaunchedEffect
        val index = if (card.animeId == SEE_MORE) items.size else items.indexOfFirst { it.id == card.animeId }
        if (index < 0) return@LaunchedEffect
        val list = rowStates.getValue(card.row)
        withFrameNanos {}
        if (list.layoutInfo.visibleItemsInfo.none { it.key == card.animeId }) {
            list.scrollToItem(index)
            // Focus can reach the card in the old place first, and the row then scrolls on to it after this. Once the row
            // settles, bring the saved card back if it still has focus. Not in this effect, which ends as focus lands.
            scope.launch {
                withFrameNanos {}
                snapshotFlow { list.isScrollInProgress }.first { !it }
                if (focused?.animeId == card.animeId && list.layoutInfo.visibleItemsInfo.none { it.key == card.animeId }) {
                    list.animateScrollToItem(index)
                }
            }
        }
    }

    // The spotlight moves on by itself until a show is picked, and waits while the rows have focus.
    val moving = turns && !inRows && spotlight != null && !spotlight.picked
    val still = LocalLook.current.moveLess
    val showsUpdate = update != null && (!inRows || (noSpotlight && (focused == null || focused?.row == shownRows.firstOrNull())))
    Box(modifier.fillMaxSize().background(NeoTheme.colors.bgBase)) {
        // Each is left out of drawing while the other covers it.
        if (!noSpotlight) {
            SpotlightBackdrop(
                spotlight?.let { it.backdrop(it.show) },
                moving,
                Modifier.graphicsLayer { alpha = if (shown > 0f) 1f else 0f },
            )
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - shown }.background(NeoTheme.colors.bgBase)) {
            BrowseBackdrop(state.rested)
            // TalkBack reads the card itself.
            FocusedShow(
                state.rested,
                Modifier.padding(start = ContentStart, top = FocusedShowTop).semantics { hideFromAccessibility() },
            )
        }
        if (!noSpotlight) {
            Box(
                Modifier
                    .fillMaxSize()
                    .onFocusChanged {
                        if (it.hasFocus) {
                            focused = null
                            hasFocus = true
                            onRest(null)
                        }
                    }.focusProperties {
                        // Out of sight behind the rows, it's still where the card is, so focus coming back from the sidebar can
                        // land here. Send it on to the card.
                        onEnter = {
                            val card = focused
                            if (requestedFocusDirection == FocusDirection.Enter && card != null) {
                                rowEntries.getValue(card.row).requestFocus()
                            }
                        }
                    }.focusGroup(),
            ) {
                val place =
                    Modifier
                        .padding(start = ContentStart, top = SpotlightTop)
                        .size(SpotlightWidth, SpotlightBottom - SpotlightTop)
                SpotlightShow(spotlight, state.progress, play, dots, topRow, onOpen, list, listFocus, onList = { card ->
                    spotlight?.let { onPick(it.index) }
                    listFor = card
                }, modifier = place.then(hide))
                val barsPlace = Modifier.align(Alignment.TopEnd).padding(top = BarsTop, end = BarsEnd)
                if (spotlight == null) {
                    SpotlightPlaceholder()
                    SpotlightBarsPlaceholder(barsPlace)
                } else {
                    PreloadSpotlight(featured ?: spotlight)
                    PreloadLogo(state.rested?.logo as? Logo.Image)
                    SpotlightDots(spotlight, dots, play, topRow, onPick, moving, barsPlace.then(hide))
                }
            }
        }
        // Scrolls the row with focus up to the keyline. The list keeps its size and is moved down under the spotlight, so
        // the space it scrolls in doesn't change while the rows come up.
        KeylineScrolling(keyline = CardKeyline) {
            LazyColumn(
                state = columnState,
                // Back from the rail, focus returns to the card it was on.
                modifier =
                    Modifier
                        .focusProperties {
                            onEnter = {
                                val card = focused
                                if (requestedFocusDirection == FocusDirection.Enter && card != null) {
                                    rowEntries.getValue(card.row).requestFocus()
                                }
                            }
                        }.padding(top = RowsTop)
                        .offset {
                            // With Move less, the rows are in their new place at once.
                            val down = if (still) (if (inRows) 0f else 1f) else shown
                            IntOffset(0, (RowsDrop * down).roundToPx())
                        }.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(RowGap),
                contentPadding = PaddingValues(top = RowsPadding, bottom = LastRowRoom),
            ) {
                for (row in shownRows) {
                    val rowState = state.rows.getValue(row)
                    item(key = row.name) {
                        // Under the spotlight only the first row shows, as the next one's heading would be cut by the
                        // screen's edge (#503).
                        val fade = if (row == shownRows.first()) Modifier else Modifier.graphicsLayer { alpha = 1f - shown }
                        HomeRowSection(
                            row = row,
                            rowState = rowState,
                            progress = state.progress,
                            listState = rowStates.getValue(row),
                            isFocusedRow = (hasFocus && focused?.row == row) || (!inRows && row == shownRows.first()),
                            initialFocus = target?.takeIf { it.row == row }?.animeId,
                            lastCard = lastCards[row],
                            entry = rowEntries.getValue(row),
                            // Up from the first row goes back to Play, or to the newer build without a spotlight.
                            up =
                                when {
                                    row != shownRows.first() -> null
                                    spotlight != null -> play
                                    noSpotlight && showsUpdate -> updateFocus
                                    else -> null
                                },
                            onOpen = onOpen,
                            onSeeMore = { onSeeMore(row) },
                            onCardFocused = { animeId, index ->
                                focused = CardKey(row, animeId, index)
                                lastCards[row] = animeId
                                hasFocus = true
                                onRest((rowState as? RowState.Loaded)?.items?.firstOrNull { it.id == animeId })
                            },
                            modifier = fade,
                        )
                    }
                }
            }
        }
        // At the top right: private mode's chip, the backup copy's while AniList isn't answering (#319), then a newer
        // build (#78), which Up from the spotlight reaches.
        Row(
            Modifier.align(Alignment.TopEnd).padding(top = StatusChipTop, end = StatusChipEnd),
            horizontalArrangement = Arrangement.spacedBy(StatusChipGap),
        ) {
            if (privateMode) {
                StatusChip(
                    NeoIcons.Lock,
                    stringResource(R.string.home_private_mode),
                    stringResource(R.string.home_private_mode_detail),
                    Modifier.testTag(PRIVATE_MODE_SIGN_TAG),
                )
            }
            if (state.saved) {
                SavedSign()
                val savedInView by rememberUpdatedState(onSavedInView)
                DisposableEffect(Unit) {
                    savedInView(true)
                    onDispose { savedInView(false) }
                }
            }
            if (update != null && showsUpdate) {
                StatusChipButton(
                    NeoIcons.Download,
                    stringResource(R.string.home_update_available, update),
                    onOpenUpdate,
                    Modifier
                        .testTag(HOME_UPDATE_TAG)
                        .focusRequester(updateFocus)
                        .focusProperties { if (noSpotlight) topRow?.let { down = it } },
                )
            }
        }
        val listing = listFor
        val listed = listing?.let { list(it.id) } as? ListButtonState.Shown
        if (listing != null && listed != null) {
            fun close() {
                listFor = null
                listFocus.requestFocus()
            }
            YourListPanel(
                listed,
                onChange = { status ->
                    onListChange(listing.id, status)
                    close()
                },
                onSave = { onListSave(listing.id, it) },
                malConnected = malConnected,
                onClose = ::close,
            )
        }
    }
}

internal const val PRIVATE_MODE_SIGN_TAG = "home-private-mode"
internal const val HOME_UPDATE_TAG = "home-update"

@Composable
private fun HomeRowSection(
    row: HomeRow,
    rowState: RowState,
    progress: Map<Int, WatchProgress>,
    listState: LazyListState,
    isFocusedRow: Boolean,
    initialFocus: Int?,
    lastCard: Int?,
    up: FocusRequester?,
    entry: FocusRequester,
    onOpen: (animeId: Int) -> Unit,
    onSeeMore: () -> Unit,
    onCardFocused: (animeId: Int, index: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dimensions = NeoTheme.dimensions
    // Continue watching is on wide cards, AniList's rows on posters.
    val wide = row == HomeRow.CONTINUE_WATCHING
    val gap = if (wide) dimensions.cardWideGap else dimensions.cardPosterGap
    Column(modifier, verticalArrangement = Arrangement.spacedBy(HeadingGap)) {
        if (rowState !is RowState.Loaded) {
            LoadingRow(wide, gap)
            return@Column
        }
        Text(
            text = stringResource(rowTitles.getValue(row)),
            // Keep the whole 24 sp line, as the design spaces rows by it.
            style = NeoTheme.typography.rowTitle.copy(lineHeightStyle = FullLine),
            color = if (isFocusedRow) NeoTheme.colors.textPrimary else NeoTheme.colors.textSecondary,
            modifier = Modifier.padding(start = ContentStart),
        )
        // Up and down enter a row on the card you left, or its first card, not the one nearest on screen.
        val entryCard = lastCard?.takeIf { id -> id == SEE_MORE || rowState.items.any { it.id == id } } ?: rowState.items.firstOrNull()?.id
        KeylineScrolling(keyline = RowInset) {
            LazyRow(
                state = listState,
                modifier =
                    Modifier
                        .padding(start = RailWidth)
                        .focusProperties {
                            onEnter = {
                                if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) {
                                    entry.requestFocus()
                                }
                            }
                        }.focusGroup(),
                contentPadding = PaddingValues(start = RowInset, end = dimensions.gridMargin),
                horizontalArrangement = Arrangement.spacedBy(gap),
            ) {
                // A card, or the See more button as SEE_MORE: focus is placed, entered and saved the same way.
                @Composable
                fun Modifier.rowItem(
                    animeId: Int,
                    index: Int,
                ): Modifier {
                    val requester = remember { FocusRequester() }
                    if (animeId == initialFocus) LaunchedEffect(Unit) { requester.requestFocus() }
                    return focusRequester(requester)
                        .then(if (animeId == entryCard) Modifier.focusRequester(entry) else Modifier)
                        .then(if (up != null) Modifier.focusProperties { this.up = up } else Modifier)
                        .onFocusChanged { if (it.isFocused) onCardFocused(animeId, index) }
                }
                itemsIndexed(rowState.items, key = { _, card -> card.id }) { index, card ->
                    val cardModifier = Modifier.testTag(homeCardTag(row, index)).rowItem(card.id, index)
                    val watched = progress[card.id]
                    when {
                        !wide -> PosterCard(card, onClick = { onOpen(card.id) }, modifier = cardModifier)
                        watched != null -> ContinueCard(card, watched, onClick = { onOpen(card.id) }, modifier = cardModifier)
                        else -> HomeCard(card, onClick = { onOpen(card.id) }, modifier = cardModifier)
                    }
                }
                // Continue watching has See more only once its shows don't all fit.
                if (!wide || rowState.items.size > CONTINUE_WATCHING_ON_SCREEN) {
                    item(key = SEE_MORE) {
                        // As tall as a card, and counted as one when it takes focus, so the row stays where it is.
                        Box(
                            Modifier.height(if (wide) dimensions.cardWideHeight else dimensions.cardPosterHeight).showsWhole(),
                            contentAlignment = Alignment.Center,
                        ) {
                            NeoButton(
                                text = stringResource(R.string.home_see_more),
                                onClick = onSeeMore,
                                trailingIcon = NeoIcons.Arrow,
                                modifier = Modifier.testTag(seeMoreTag(row)).rowItem(SEE_MORE, rowState.items.size),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Pulsing shapes in the place of a row's heading and cards while it loads, so nothing moves when it arrives. */
@Composable
private fun LoadingRow(
    wide: Boolean,
    gap: Dp,
) {
    val dimensions = NeoTheme.dimensions
    Box(Modifier.padding(start = ContentStart).height(HeadingHeight), contentAlignment = Alignment.CenterStart) {
        Skeleton(150.dp, 18.dp)
    }
    Row(Modifier.padding(start = ContentStart), horizontalArrangement = Arrangement.spacedBy(gap)) {
        repeat(if (wide) 4 else 6) {
            if (wide) {
                Skeleton(dimensions.cardWideWidth, dimensions.cardWideHeight, radius = dimensions.radiusCard)
            } else {
                Skeleton(dimensions.cardPosterWidth, dimensions.cardPosterHeight, radius = dimensions.radiusCard)
            }
        }
    }
}

/** A pulsing shape where something is loading. It shows after a moment, so what loads at once never flashes one. */
@Composable
internal fun Skeleton(
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    radius: Dp = 6.dp,
) {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(SKELETON_DELAY_MILLIS)
        late = true
    }
    Box(
        modifier
            .size(width, height)
            .graphicsLayer { alpha = if (late) 1f else 0f }
            .placeholder(NeoTheme.colors.bgHigh, RoundedCornerShape(radius), rememberPulse()),
    )
}

private const val SKELETON_DELAY_MILLIS = 300L

// With no logos, so nothing waits for one that won't show.
private fun Spotlight.inWords(): Spotlight = copy(logos = shows.associate { it.id to Logo.None })

/** Starts loading every featured show's art and logo, so each fades in as soon as the spotlight moves on. */
@Composable
private fun PreloadSpotlight(spotlight: Spotlight) {
    val context = LocalPlatformContext.current
    LaunchedEffect(spotlight.shows, spotlight.logos, spotlight.fanArt) {
        val loader = SingletonImageLoader.get(context)
        spotlight.shows.forEach { show ->
            spotlight.backdrop(show)?.let { loader.enqueue(ImageRequest.Builder(context).data(it).build()) }
            (spotlight.logo(show.id) as? Logo.Image)?.let { loader.enqueue(logoRequest(context, it.url)) }
        }
    }
}

/**
 * [spotlight] once its first show can come in one go: its story and reason, backdrop and logo. Until then null, so the
 * spotlight keeps its placeholders. After five seconds it comes anyway, with the title in words if the logo hasn't
 * loaded. Later shows load while the one before is showing.
 */
@Composable
private fun rememberFirstShow(spotlight: Spotlight?): Spotlight? {
    var ready by rememberSaveable { mutableStateOf(false) }
    // The show whose logo hadn't loaded when the wait ran out.
    var gaveUpOn by rememberSaveable { mutableStateOf<Int?>(null) }
    var logoLoaded by remember { mutableStateOf(false) }
    if (spotlight == null) return null
    if (!ready) {
        val current by rememberUpdatedState(spotlight)
        LaunchedEffect(Unit) {
            delay(FIRST_SHOW_WAIT_MILLIS)
            current.show.id
                .takeIf { current.logo(it) != Logo.None && !logoLoaded }
                ?.let { gaveUpOn = it }
            ready = true
        }
        val show = spotlight.show
        val logo = spotlight.logo(show.id)
        val context = LocalPlatformContext.current
        LaunchedEffect(spotlight.detailsLoaded && logo != Logo.Loading) {
            if (!spotlight.detailsLoaded || logo == Logo.Loading) return@LaunchedEffect
            val loader = SingletonImageLoader.get(context)
            coroutineScope {
                spotlight.backdrop(show)?.let { launch { loader.execute(ImageRequest.Builder(context).data(it).build()) } }
                (logo as? Logo.Image)?.let {
                    launch {
                        loader.execute(logoRequest(context, it.url))
                        logoLoaded = true
                    }
                }
            }
            ready = true
        }
        return null
    }
    return gaveUpOn?.let { spotlight.copy(logos = spotlight.logos + (it to Logo.None)) } ?: spotlight
}

/**
 * The rows of [chosen] to list: the ones that haven't failed, without Continue watching while there's nothing in it. With
 * none of them left, the others show when [anyIfNone], so Home is never empty.
 */
private fun HomeState.shownRows(
    chosen: Set<HomeRow>,
    anyIfNone: Boolean,
): List<HomeRow> {
    val ready =
        HomeRow.entries.filter { row ->
            val state = rows[row]
            state != null && state != RowState.Failed && !(row == HomeRow.CONTINUE_WATCHING && state == RowState.Loaded(emptyList()))
        }
    return ready.filter { it in chosen }.ifEmpty { if (anyIfNone) ready else emptyList() }
}

/**
 * The saved card if it's still there, or the card now in its place if its row reloaded without it.
 * With nothing saved, the first card of the first row that loads, waiting for rows above it.
 */
private fun HomeState.focusTarget(
    saved: CardKey?,
    shown: List<HomeRow>,
): CardKey? {
    val rows = if (saved != null && saved.row in shown) listOf(saved.row) + shown else shown
    for (row in rows) {
        val items =
            when (val rowState = this.rows[row]) {
                RowState.Loading -> return null
                is RowState.Loaded -> rowState.items
                else -> emptyList()
            }
        if (items.isEmpty()) continue
        if (row != saved?.row) return CardKey(row, items.first().id, 0)
        if (saved.animeId == SEE_MORE || items.any { it.id == saved.animeId }) return saved
        // Continue watching is in the order you watched, so a show that left it has nothing in its place.
        if (row == HomeRow.CONTINUE_WATCHING) return CardKey(row, items.first().id, 0)
        val index = saved.index.coerceAtMost(items.lastIndex)
        return CardKey(row, items[index].id, index)
    }
    return null
}
