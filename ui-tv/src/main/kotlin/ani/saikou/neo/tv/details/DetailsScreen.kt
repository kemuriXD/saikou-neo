package ani.saikou.neo.tv.details

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.ListButtonState
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.AnimeSeason
import ani.saikou.neo.shared.catalogue.Relation
import ani.saikou.neo.shared.details.DetailsSection
import ani.saikou.neo.shared.details.DetailsState
import ani.saikou.neo.shared.details.EpisodeMark
import ani.saikou.neo.shared.details.Ratings
import ani.saikou.neo.shared.details.nextEntry
import ani.saikou.neo.shared.details.previewText
import ani.saikou.neo.shared.details.scoreOutOfTen
import ani.saikou.neo.shared.details.sections
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.home.PickUp
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.displayTitle
import ani.saikou.neo.tv.home.formatName
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.FocusMemory
import ani.saikou.neo.tv.ui.ListButton
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoButtonRow
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.RememberFocus
import ani.saikou.neo.tv.ui.ReportThisButton
import ani.saikou.neo.tv.ui.SavedSign
import ani.saikou.neo.tv.ui.ShowTitle
import ani.saikou.neo.tv.ui.StatusChipEnd
import ani.saikou.neo.tv.ui.StatusChipTop
import ani.saikou.neo.tv.ui.YourListPanel
import ani.saikou.neo.tv.ui.logoRequest
import ani.saikou.neo.tv.ui.outerGlow
import ani.saikou.neo.tv.ui.remembersFocus
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext

internal const val DETAILS_META_TAG = "details-meta"
internal const val DETAILS_HERO_TAG = "details-hero"
internal const val DETAILS_SYNOPSIS_TAG = "details-synopsis"
internal const val DETAILS_LOADING_TAG = "details-loading"
internal const val DETAILS_OVERVIEW_TAB_TAG = "details-tab-overview"
internal const val DETAILS_COMPACT_TITLE_TAG = "details-compact-title"
internal const val DETAILS_HEADER_TAG = "details-header"
internal const val DETAILS_HEADER_LOGO_TAG = "details-header-logo"
internal const val DETAILS_HEADER_TITLE_TAG = "details-header-title"
internal const val DETAILS_TITLE_TAG = "details-title"
internal const val DETAILS_LOGO_TAG = "details-logo"
internal const val DETAILS_MAIN_BUTTON_TAG = "details-main-button"
internal const val DETAILS_EPISODES_BUTTON_TAG = "details-episodes-button"
internal const val DETAILS_RATING_TAG = "details-rating"
internal const val DETAILS_RATINGS_TAG = "details-ratings"
internal const val DETAILS_STREAMS_CRUMB_TAG = "details-streams-crumb"

/** One site's rating in the facts, by the site's name, such as "IMDb". */
internal fun ratingTag(site: String) = "details-rating-$site"

// The Overview tabs rest at 346 dp, with the section peeking below the screen. The design's 352 dp would cut off the end of
// the synopsis. The title block sits on them, its buttons 34 dp above, however tall the title is. Focus in a section lifts
// the page so the tabs sit 12 dp under a small header.
private val HeroGap = 34.dp
private val HeroWidth = 440.dp
private val OverviewTop = 346.dp
private val LiftedTabsGap = 12.dp

// From the design: the lifted page keeps a 40 dp header at the top, with the logo at its full height.
private val HeaderTop = 24.dp
private val HeaderEnd = 48.dp
private val HeaderHeight = 40.dp
private val HeaderLogoWidth = 200.dp
private val HeaderTitleGap = 10.dp

// From the design: the streams' breadcrumb takes the tabs' place, with the page 18 dp under it.
private val StreamsCrumbHeight = 34.dp
private val StreamsGap = 18.dp

// A long title wraps at the title block's width, onto two lines at most.
private val HeaderTitleWidth = HeroWidth
private const val HEADER_TITLE_LINES = 2
private val SynopsisBorder = 2.dp

// From the design: the buttons sit a little further below the genres than the lines above sit apart.
private val ButtonsGap = 8.dp

private val FullLine = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

// About 70 characters a line, a comfortable read from the sofa.
private val SynopsisWidth = 520.dp
private val SynopsisCaptionGap = 6.dp
private const val SYNOPSIS_PREVIEW_LINES = 2
private const val SYNOPSIS_FOCUS_SCALE = 1.025f

// A first visit downloads the logo once the art is found. Not loaded by now, it stays words for the visit.
private const val LOGO_WAIT_MILLIS = 1_500L

internal val seasonNames =
    mapOf(
        AnimeSeason.WINTER to R.string.details_season_winter,
        AnimeSeason.SPRING to R.string.details_season_spring,
        AnimeSeason.SUMMER to R.string.details_season_summer,
        AnimeSeason.FALL to R.string.details_season_fall,
    )

/**
 * One anime over its dimmed art: what it is at the top, and an Overview with a short synopsis and the facts below.
 * Selecting the synopsis opens all of it, notes included. With [streams], selecting an episode shows its streams on the
 * lifted page, and Back, or the page's own way back, returns to the episode. [openStreams] is an episode picked in the
 * player's drawer, which opens the same way, and [onStreamsOpened] says it has. Resume or Play calls [onPlay], which plays
 * the episode it names or opens its streams (#499). When AniList and this TV disagree, it first asks where to pick up,
 * and [onKeepAniList] or [onKeepThisTv] says which was picked before [onPlay]. Signed in, the list button
 * shows the show's [list] status, and picking one in its panel calls [onListChange] with it, or null to remove the show.
 * Signed in, holding OK on an episode opens its menu, and [onMark] gets the episode and whether it was marked watched.
 * Showing Watch order calls [onWatchOrderShown], so Chiaki's order is asked for only then (ADR 0088).
 */
@Composable
fun DetailsScreen(
    state: DetailsState,
    modifier: Modifier = Modifier,
    onOpen: (animeId: Int) -> Unit = {},
    onRecommendations: () -> Unit = {},
    streams: (@Composable (episode: Int, back: () -> Unit, modifier: Modifier) -> Unit)? = null,
    openStreams: Int? = null,
    onStreamsOpened: () -> Unit = {},
    onPlay: () -> Unit = {},
    onKeepAniList: () -> Unit = {},
    onKeepThisTv: () -> Unit = {},
    list: ListButtonState = ListButtonState.Hidden,
    onListChange: (ListStatus?) -> Unit = {},
    onMark: (episode: Int, watched: Boolean) -> Unit = { _, _ -> },
    onRetry: () -> Unit = {},
    onFailedInView: (Boolean) -> Unit = {},
    hideSpoilers: Boolean = false,
    onWatchOrderShown: () -> Unit = {},
) = RememberFocus { focus ->
    DetailsPage(
        state,
        focus,
        modifier,
        onOpen,
        onRecommendations,
        streams,
        openStreams,
        onStreamsOpened,
        onPlay,
        onKeepAniList,
        onKeepThisTv,
        list,
        onListChange,
        onMark,
        onRetry,
        onFailedInView,
        hideSpoilers,
        onWatchOrderShown,
    )
}

@Composable
private fun DetailsPage(
    state: DetailsState,
    focus: FocusMemory,
    modifier: Modifier,
    onOpen: (animeId: Int) -> Unit,
    onRecommendations: () -> Unit,
    streams: (@Composable (episode: Int, back: () -> Unit, modifier: Modifier) -> Unit)?,
    openStreams: Int?,
    onStreamsOpened: () -> Unit,
    onPlay: () -> Unit,
    onKeepAniList: () -> Unit,
    onKeepThisTv: () -> Unit,
    list: ListButtonState,
    onListChange: (ListStatus?) -> Unit,
    onMark: (episode: Int, watched: Boolean) -> Unit,
    onRetry: () -> Unit,
    onFailedInView: (Boolean) -> Unit,
    hideSpoilers: Boolean,
    onWatchOrderShown: () -> Unit,
) {
    // Set while asking where to pick up.
    var asking by rememberSaveable { mutableStateOf(false) }
    var listing by rememberSaveable { mutableStateOf(false) }
    val listFocus = remember { FocusRequester() }
    var reading by rememberSaveable { mutableStateOf(false) }
    var hasRead by rememberSaveable { mutableStateOf(false) }
    var lifted by rememberSaveable { mutableStateOf(false) }
    var section by rememberSaveable { mutableStateOf(DetailsSection.OVERVIEW) }
    // Set as a poster or See more opens another screen, so focus leaving for it doesn't lower the page. Coming back, focus
    // returns to what opened it, and the page can lower again.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { opened = false }
    // The episode whose streams show on the lifted page. The episodes stay underneath, so Back can return to the one picked.
    var streamsFor by rememberSaveable { mutableStateOf<Int?>(null) }
    var picked by rememberSaveable { mutableStateOf<Int?>(null) }
    val pickedFocus = remember { FocusRequester() }
    // The episode whose menu is open, and where its row is (ADR 0052).
    var menuFor by remember { mutableStateOf<Pair<AniZipEpisode, Rect>?>(null) }
    LaunchedEffect(openStreams) {
        val episode = openStreams ?: return@LaunchedEffect
        // Opened by the main button, the page lifts onto the episodes, as if the episode had been picked there.
        section = DetailsSection.EPISODES
        lifted = true
        picked = episode
        streamsFor = episode
        onStreamsOpened()
    }
    val loaded = state as? DetailsState.Loaded
    val mainFocus = remember { FocusRequester() }
    val tabFocus = remember { FocusRequester() }
    val synopsisFocus = remember { FocusRequester() }
    val episodesFocus = remember { FocusRequester() }
    val nextEpisodeFocus = remember { FocusRequester() }
    val streamsFocus = remember { FocusRequester() }
    // Set by the main button, for the Episodes section to take focus once it's shown.
    var toEpisodes by remember { mutableStateOf(false) }
    val hasEpisodes = loaded != null && DetailsSection.EPISODES in loaded.sections
    // Coming back to Details, focus returns to what had it. Otherwise it starts on the main button, or on the tabs for a
    // show with no episodes yet, and returns to the synopsis when the reader closes. The page stays composed under the
    // reader, so the synopsis is listening when focus comes back. With an episode's streams open, they take it, as the
    // rest of the page is out of sight under them.
    LaunchedEffect(loaded != null, reading) {
        if (loaded == null || reading) return@LaunchedEffect
        focus.restoreOr {
            when {
                streamsFor != null && streams != null -> streamsFocus.requestFocus()
                hasRead -> synopsisFocus.requestFocus()
                hasEpisodes -> mainFocus.requestFocus()
                else -> tabFocus.requestFocus()
            }
        }
    }
    // Down in a section, Back first brings the page back to the top. Back again leaves Details.
    BackHandler(enabled = lifted && !reading) {
        (if (hasEpisodes) mainFocus else tabFocus).requestFocus()
        lifted = false
    }
    // Registered after the one above, so it comes first.
    BackHandler(enabled = streamsFor != null) { streamsFor = null }
    LaunchedEffect(streamsFor) { if (streamsFor == null && picked != null) pickedFocus.requestFocus() }
    val dimensions = NeoTheme.dimensions
    val overviewLift = loaded?.let { overviewLift(it) } ?: 0.dp
    // Lifted, a section has the rest of the screen under the tabs.
    val screenHeight =
        with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.height
                .toDp()
        }
    val sectionRoom = (screenHeight - (OverviewTop - overviewLift) - TabsAboveSection).coerceAtLeast(0.dp)
    val lift by animateDpAsState(
        targetValue = if (lifted) -overviewLift else 0.dp,
        animationSpec = tween(dimensions.durationBackdropMillis, easing = dimensions.easeStandard),
        label = "lift",
    )
    Box(modifier.fillMaxSize().background(NeoTheme.colors.ink)) {
        Backdrop(loaded?.backdrop) { if (overviewLift > 0.dp) lift / -overviewLift else 0f }
        val margin = Modifier.padding(start = dimensions.gridMargin)
        when (state) {
            DetailsState.Loading -> {
                LoadingPage(margin)
            }

            is DetailsState.Loaded -> {
                // The rest of the page stays composed under an episode's streams, out of sight. Focus coming in from
                // nowhere, as when a request made while the last screen fades out is lost, goes to the streams (#606).
                Box(
                    Modifier
                        .fillMaxSize()
                        .offset { IntOffset(0, lift.roundToPx()) }
                        .focusProperties { onEnter = { if (streamsFor != null && streams != null) streamsFocus.requestFocus() } }
                        .focusGroup(),
                ) {
                    Hero(
                        details = state.details,
                        logo = state.logo,
                        progress = state.resume,
                        plays = state.playsEpisode,
                        // The main button plays, asking first where to pick up if AniList and this TV disagree, and
                        // Episodes goes to them. Without any episodes, there's nothing for either to do.
                        onMain =
                            if (hasEpisodes) {
                                { if (state.pickUp is PickUp.Ask) asking = true else onPlay() }
                            } else {
                                null
                            },
                        onEpisodes = {
                            section = DetailsSection.EPISODES
                            toEpisodes = true
                        },
                        mainFocus = mainFocus,
                        ratings = state.ratings,
                        list = list as? ListButtonState.Shown,
                        listFocus = listFocus,
                        onList = { listing = true },
                        modifier =
                            margin
                                .width(HeroWidth)
                                .onTheTabs()
                                .graphicsLayer { alpha = 1f - lift / -overviewLift },
                    )
                    val sections = state.sections
                    DetailsSections(
                        sections = sections,
                        selected = { section.takeIf { it in sections } ?: sections.first() },
                        onSelect = { section = it },
                        // The reader, the episode menu and another show's Details take focus from the page without lowering it.
                        onInside = { inside -> if (!reading && !opened && streamsFor == null && menuFor == null) lifted = inside },
                        // Measured at full height, so it runs past the bottom of the screen until the page lifts.
                        modifier =
                            margin
                                .padding(top = OverviewTop)
                                .wrapContentHeight(Alignment.Top, unbounded = true)
                                .focusRequester(tabFocus)
                                .then(
                                    if (streamsFor != null) {
                                        Modifier.graphicsLayer { alpha = 0f }.clearAndSetSemantics {}
                                    } else {
                                        Modifier
                                    },
                                ),
                    ) { shown ->
                        when (shown) {
                            DetailsSection.OVERVIEW -> {
                                Overview(
                                    state = state,
                                    reading = reading,
                                    synopsisFocus = synopsisFocus,
                                    onRead = {
                                        reading = true
                                        hasRead = true
                                    },
                                )
                            }

                            DetailsSection.EPISODES -> {
                                val episodes = state.episodes
                                if (episodes != null) {
                                    EpisodesSection(
                                        list = episodes,
                                        backdrop = state.backdrop,
                                        progress = state.place,
                                        nextFocus = nextEpisodeFocus,
                                        height = sectionRoom,
                                        modifier = Modifier.focusRequester(episodesFocus),
                                        onPick = { episode ->
                                            if (streams != null) {
                                                picked = episode.number
                                                streamsFor = episode.number
                                            }
                                        },
                                        picked = picked,
                                        pickedFocus = pickedFocus,
                                        aniList = state.aniList?.progress,
                                        thisTvCounts = state.aniList?.sendsWatching == false,
                                        hideSpoilers = hideSpoilers,
                                        nextEntry = state.details.nextEntry() != null,
                                        onNextEntry = {
                                            state.details.nextEntry()?.let {
                                                opened = true
                                                onOpen(it.id)
                                            }
                                        },
                                        onMenu =
                                            if (state.aniList == null) {
                                                null
                                            } else {
                                                { episode, row ->
                                                    // So focus comes back to it.
                                                    picked = episode.number
                                                    menuFor = episode to row
                                                }
                                            },
                                        // On the next episode to watch, in its range, or into the section if it isn't listed.
                                        toNext = toEpisodes,
                                        onToNext = { focused ->
                                            if (!focused) episodesFocus.requestFocus()
                                            toEpisodes = false
                                        },
                                    )
                                }
                            }

                            DetailsSection.WATCH_ORDER -> {
                                // The latest callback, so a new one doesn't restart the effect and ask again.
                                val shown by rememberUpdatedState(onWatchOrderShown)
                                LaunchedEffect(Unit) { shown() }
                                WatchOrderSection(
                                    details = state.details,
                                    chiaki = state.chiaki,
                                    progress = state.place,
                                    onOpen = {
                                        opened = true
                                        onOpen(it)
                                    },
                                )
                            }

                            DetailsSection.RECOMMENDATIONS -> {
                                PosterRowSection(
                                    cards = state.details.recommendations,
                                    onOpen = {
                                        opened = true
                                        onOpen(it)
                                    },
                                    seeMore =
                                        if (state.details.moreRecommendations) {
                                            {
                                                opened = true
                                                onRecommendations()
                                            }
                                        } else {
                                            null
                                        },
                                )
                            }
                        }
                    }
                }
                val episode = streamsFor
                if (episode != null && streams != null) {
                    // In the tabs' place on the lifted page, which stays lifted underneath, with the rest of the screen
                    // below for the servers.
                    Column(
                        margin.padding(top = (OverviewTop + lift).coerceAtLeast(0.dp)),
                        verticalArrangement = Arrangement.spacedBy(StreamsGap),
                    ) {
                        StreamsCrumb(
                            episode,
                            state.episodes
                                ?.episodes
                                ?.firstOrNull { it.number == episode }
                                ?.title,
                        )
                        // Its own page for each episode, as coming back from the player can change it in place.
                        key(episode) { streams(episode, { streamsFor = null }, Modifier.focusRequester(streamsFocus)) }
                    }
                }
                AnimatedVisibility(visible = lifted, enter = fadeIn(), exit = fadeOut()) {
                    LiftedHeader(state, margin.padding(top = HeaderTop, end = HeaderEnd))
                }
                // AniList failed, so this is what it last sent for the show (#319). Where Home puts its signs.
                if (state.saved) {
                    SavedSign(Modifier.align(Alignment.TopEnd).padding(top = StatusChipTop, end = StatusChipEnd))
                }
            }

            is DetailsState.Failed -> {
                LoadFailed(state.offline, onRetry, onFailedInView, margin.onTheTabs())
            }
        }
        // Over the page rather than instead of it, so the page keeps its place underneath.
        if (reading && loaded != null) {
            SynopsisReader(loaded.details.card.displayTitle(), loaded.synopsis, onClose = { reading = false })
        }
        val menu = menuFor
        if (menu != null && loaded != null) {
            val (episode, row) = menu

            fun close() {
                menuFor = null
                pickedFocus.requestFocus()
            }
            EpisodeMenu(
                show = loaded.details.card.displayTitle(),
                title =
                    episode.title?.let { stringResource(R.string.details_episode_titled, episode.number, it) }
                        ?: stringResource(R.string.details_episode_number, episode.number),
                episode = episode.number,
                watched = loaded.markFor(episode.number) == EpisodeMark.Watched,
                row = row,
                onMark = { watched ->
                    onMark(episode.number, watched)
                    close()
                },
                onClose = ::close,
            )
        }
        val listed = list as? ListButtonState.Shown
        if (listing && loaded != null && listed != null) {
            fun close() {
                listing = false
                listFocus.requestFocus()
            }
            YourListPanel(loaded.details.card.displayTitle(), listed, onChange = { status ->
                onListChange(status)
                close()
            }, onClose = ::close)
        }
        val asked = loaded?.pickUp as? PickUp.Ask
        if (asking && asked != null) {
            fun carryOn(keep: () -> Unit) {
                keep()
                asking = false
                onPlay()
            }
            PickUpDialog(
                show = loaded.details.card.displayTitle(),
                asked = asked,
                art = loaded.backdrop,
                onAniList = { carryOn(onKeepAniList) },
                onThisTv = { carryOn(onKeepThisTv) },
                onClose = {
                    asking = false
                    mainFocus.requestFocus()
                },
            )
        }
    }
}

@Composable
private fun Hero(
    details: AnimeDetails,
    logo: Logo,
    progress: WatchProgress?,
    plays: Int,
    onMain: (() -> Unit)?,
    onEpisodes: () -> Unit,
    mainFocus: FocusRequester,
    ratings: Ratings,
    list: ListButtonState.Shown?,
    listFocus: FocusRequester,
    onList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    val card = details.card
    // Unseen until the title is the logo or words for good, then all of it fades in at once, so nothing moves.
    var settled by remember(logo) { mutableStateOf(false) }
    val shown by animateFloatAsState(
        targetValue = if (settled) 1f else 0f,
        animationSpec = tween(NeoTheme.dimensions.durationBackdropMillis / 2),
        label = "hero",
    )
    val unseen = if (settled) Modifier else Modifier.semantics { hideFromAccessibility() }
    // As on the spotlight: the title first, then its genres and how many episodes it has.
    Column(
        modifier.testTag(DETAILS_HERO_TAG).graphicsLayer { alpha = shown }.then(unseen),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val title = card.displayTitle()
        val words: @Composable () -> Unit = {
            Text(
                text = title,
                style = NeoTheme.typography.headline,
                color = colors.paper,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag(DETAILS_TITLE_TAG),
            )
        }
        ShowTitle(title, logo, DETAILS_LOGO_TAG, LOGO_WAIT_MILLIS, placeholder = words, onSettled = { settled = true }, text = words)
        val episodes = card.episodes?.let { pluralStringResource(R.plurals.home_episodes, it, it) }
        val meta = (details.genres + listOfNotNull(episodes)).joinToString(" · ")
        if (meta.isNotEmpty()) {
            Text(
                text = meta,
                style = NeoTheme.typography.label.copy(fontWeight = FontWeight.Medium),
                color = colors.textMuted,
                modifier = Modifier.testTag(DETAILS_META_TAG),
            )
        }
        if (ratings.headline != null) TopRatings(ratings)
        // Resume or Play, and Episodes beside it. A show with none yet can still go on the list.
        if (onMain != null || list != null) {
            // The buttons can run past the hero, as in the design, rather than squeeze the last one.
            NeoButtonRow(Modifier.padding(top = ButtonsGap).wrapContentWidth(Alignment.Start, unbounded = true)) {
                onMain?.let {
                    // Focus grows it from its middle, so room for that keeps the gap to Episodes.
                    val density = LocalDensity.current
                    val grows = NeoTheme.dimensions.focusScale - 1
                    var width by remember { mutableIntStateOf(0) }
                    Box(Modifier.padding(end = with(density) { (width * grows / 2).toDp() })) {
                        NeoButton(
                            text =
                                progress?.let { stringResource(R.string.details_resume, it.episode, it.minutesLeft) }
                                    ?: stringResource(R.string.details_play, plays),
                            onClick = it,
                            icon = NeoIcons.Play,
                            modifier =
                                Modifier
                                    .onSizeChanged { size -> width = size.width }
                                    .focusRequester(mainFocus)
                                    .remembersFocus("main")
                                    .testTag(DETAILS_MAIN_BUTTON_TAG),
                        )
                    }
                    NeoButton(
                        text = stringResource(R.string.details_episodes),
                        onClick = onEpisodes,
                        modifier = Modifier.remembersFocus("episodes").testTag(DETAILS_EPISODES_BUTTON_TAG),
                    )
                }
                list?.let { ListButton(it, onClick = onList, modifier = Modifier.focusRequester(listFocus).remembersFocus("list")) }
            }
        }
    }
}

/**
 * What Details shows when the show didn't load: Try again, which has focus, calls [onRetry]. [offline] says there's no
 * connection, and that Details tries again by itself. [onInView] is called with true while it's shown and false once it
 * isn't (#598).
 */
@Composable
private fun LoadFailed(
    offline: Boolean,
    onRetry: () -> Unit,
    onInView: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val retry = remember { FocusRequester() }
    LaunchedEffect(Unit) { retry.requestFocus() }
    DisposableEffect(Unit) {
        onInView(true)
        onDispose { onInView(false) }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = stringResource(if (offline) R.string.details_offline else R.string.details_failed),
            style = NeoTheme.typography.bodyLarge,
            color = NeoTheme.colors.paper,
        )
        NeoButtonRow {
            NeoButton(stringResource(R.string.try_again), onClick = onRetry, modifier = Modifier.focusRequester(retry))
            ReportThisButton(ReportCategory.OTHER)
        }
        if (offline) {
            Text(
                text = stringResource(R.string.details_offline_retrying),
                style = NeoTheme.typography.body,
                color = NeoTheme.colors.textFaint,
            )
        }
    }
}

/**
 * The top of the lifted page: the logo small, or the title in words on one line, then the rating and what the show is.
 * A small logo can be hard to read, so the title follows it in words on a line of its own.
 */
@Composable
private fun LiftedHeader(
    state: DetailsState.Loaded,
    modifier: Modifier = Modifier,
) = Column(modifier, verticalArrangement = Arrangement.spacedBy(HeaderTitleGap)) {
    val colors = NeoTheme.colors
    val title = state.details.card.displayTitle()
    val logo = state.logo as? Logo.Image
    var failed by remember(logo) { mutableStateOf(false) }
    val showsLogo = logo != null && !failed
    Row(
        Modifier.fillMaxWidth().height(HeaderHeight).testTag(DETAILS_HEADER_TAG),
        horizontalArrangement = Arrangement.spacedBy(NeoTheme.dimensions.space4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (logo != null && showsLogo) {
            val context = LocalPlatformContext.current
            AsyncImage(
                model = remember(logo.url) { logoRequest(context, logo.url) },
                contentDescription = title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                onError = { failed = true },
                modifier = Modifier.height(HeaderHeight).widthIn(max = HeaderLogoWidth).testTag(DETAILS_HEADER_LOGO_TAG),
            )
        } else {
            Text(
                text = title,
                style = NeoTheme.typography.title.copy(fontWeight = FontWeight.Bold),
                color = colors.paper,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false).testTag(DETAILS_COMPACT_TITLE_TAG),
            )
        }
        Text(
            text = state.headerMeta(),
            style = NeoTheme.typography.caption.copy(fontWeight = FontWeight.Medium),
            color = colors.textMuted,
            maxLines = 1,
        )
    }
    if (showsLogo) {
        Text(
            text = title,
            style = NeoTheme.typography.label,
            color = colors.paper,
            maxLines = HEADER_TITLE_LINES,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = HeaderTitleWidth).testTag(DETAILS_HEADER_TITLE_TAG),
        )
    }
}

/** Where the streams came from: Episodes, then the episode, such as "E8 · The Cleanup Crew". */
@Composable
private fun StreamsCrumb(
    episode: Int,
    title: String?,
) = Row(
    Modifier.height(StreamsCrumbHeight).semantics(mergeDescendants = true) {}.testTag(DETAILS_STREAMS_CRUMB_TAG),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val colors = NeoTheme.colors
    Text(text = stringResource(R.string.details_episodes), style = NeoTheme.typography.body, color = colors.textMuted)
    Icon(NeoIcons.Chevron, contentDescription = null, tint = colors.textFaint, modifier = Modifier.size(12.dp))
    Text(
        text =
            if (title != null) {
                stringResource(R.string.streams_episode_titled, episode, title)
            } else {
                stringResource(R.string.streams_episode, episode)
            },
        style = NeoTheme.typography.rowTitle,
        color = colors.paper,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** How far the page lifts, so the tabs sit [LiftedTabsGap] under the header, however many lines its title takes. */
@Composable
private fun overviewLift(state: DetailsState.Loaded): Dp {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val style = NeoTheme.typography.label
    val title = state.details.card.displayTitle()
    // Under a logo, the title follows in words. Without one, it's in the header's row.
    val titleLine =
        if (state.logo is Logo.Image) {
            val maxWidth = with(density) { HeaderTitleWidth.roundToPx() }
            val height =
                remember(title, style, maxWidth) {
                    measurer
                        .measure(
                            title,
                            style,
                            overflow = TextOverflow.Ellipsis,
                            maxLines = HEADER_TITLE_LINES,
                            constraints = Constraints(maxWidth = maxWidth),
                        ).size
                        .height
                }
            HeaderTitleGap + with(density) { height.toDp() }
        } else {
            0.dp
        }
    return OverviewTop - (HeaderTop + HeaderHeight + titleLine + LiftedTabsGap)
}

/** The rating in paper, then what the show is, such as "★ 8.4/10 · TV · 2025 · 22 eps". */
@Composable
private fun DetailsState.Loaded.headerMeta(): AnnotatedString {
    val card = details.card
    val rating = scoreOutOfTen(ratings.headline)?.let { stringResource(R.string.details_header_rating, it) }
    val episodes = card.episodes?.let { pluralStringResource(R.plurals.details_header_episodes, it, it) }
    val rest = listOfNotNull(card.formatName(), card.seasonYear?.toString(), episodes)
    val paper = NeoTheme.colors.paper
    return buildAnnotatedString {
        rating?.let { withStyle(SpanStyle(color = paper)) { append(it) } }
        if (rating != null && rest.isNotEmpty()) append(" · ")
        append(rest.joinToString(" · "))
    }
}

/** The show's headline rating out of 10 with a star, such as "★ 8.6/10", then a film's Rotten Tomatoes beside it. */
@Composable
private fun TopRatings(ratings: Ratings) {
    Row(
        modifier = Modifier.padding(top = ButtonsGap),
        horizontalArrangement = Arrangement.spacedBy(NeoTheme.dimensions.space6),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ratings.headline?.let { HeadlineRating(it) }
        ratings.rottenTomatoes?.let { SiteRating(R.string.rating_rotten_tomatoes, R.drawable.rating_rotten_tomatoes, it) }
    }
}

@Composable
private fun HeadlineRating(rating: Int) {
    val score = scoreOutOfTen(rating).orEmpty()
    val description = stringResource(R.string.details_rating, score)
    Row(
        modifier = Modifier.testTag(DETAILS_RATING_TAG).clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(NeoTheme.dimensions.space2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(NeoIcons.Star, contentDescription = null, tint = NeoTheme.colors.accentText, modifier = Modifier.size(18.dp))
        // The score and "/10" differ in size, so they share a baseline rather than a bottom edge.
        Row {
            Text(
                text = score,
                style = NeoTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = NeoTheme.colors.paper,
                modifier = Modifier.alignByBaseline(),
            )
            Text(
                text = stringResource(R.string.details_out_of_ten),
                style = NeoTheme.typography.label,
                color = NeoTheme.colors.textMuted,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}

/** The facts and ratings, then a short synopsis. */
@Composable
private fun Overview(
    state: DetailsState.Loaded,
    reading: Boolean,
    synopsisFocus: FocusRequester,
    onRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dimensions = NeoTheme.dimensions
    // The synopsis box sits a padding's width left, so its text lines up with the grid margin.
    val outdent = Modifier.offset(x = -dimensions.space4)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Facts(state.details, state.ratings, Modifier.padding(top = dimensions.space1))
        state.synopsis.story?.let { story ->
            // A caption like each fact's, clear of the outline focus draws around the synopsis.
            Column(verticalArrangement = Arrangement.spacedBy(SynopsisCaptionGap)) {
                Text(
                    text = stringResource(R.string.details_synopsis),
                    style = NeoTheme.typography.caption,
                    color = NeoTheme.colors.textFaint,
                )
                SynopsisPreview(
                    story = story,
                    enabled = !reading,
                    onRead = onRead,
                    modifier = outdent.focusRequester(synopsisFocus).remembersFocus("synopsis"),
                )
            }
        }
    }
}

/** The start of the synopsis, with no box of its own until focus outlines it. Selecting it opens the reader. */
@Composable
private fun SynopsisPreview(
    story: String,
    enabled: Boolean,
    onRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    val shape = RoundedCornerShape(dimensions.radiusCard)
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val focus by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(dimensions.durationFocusMillis, easing = dimensions.easeStandard),
        label = "focus",
    )
    Surface(
        onClick = onRead,
        enabled = enabled,
        // The box grows and glows on its own layer, so the glow stays outside the border and grows with it.
        modifier =
            modifier
                .width(SynopsisWidth)
                .graphicsLayer {
                    val scale = 1f + (SYNOPSIS_FOCUS_SCALE - 1f) * focus
                    scaleX = scale
                    scaleY = scale
                }.outerGlow(colors.lift.copy(alpha = colors.lift.alpha * focus), dimensions.glowFocus, dimensions.radiusCard)
                .testTag(DETAILS_SYNOPSIS_TAG),
        shape = ClickableSurfaceDefaults.shape(shape),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent,
                contentColor = colors.textMuted,
                focusedContainerColor = Color.Transparent,
                focusedContentColor = colors.paper,
                pressedContainerColor = Color.Transparent,
                pressedContentColor = colors.paper,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = colors.textMuted,
            ),
        border =
            ClickableSurfaceDefaults.border(
                border = Border(BorderStroke(SynopsisBorder, Color.Transparent), shape = shape),
                focusedBorder = Border(BorderStroke(SynopsisBorder, colors.focus), shape = shape),
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        interactionSource = interactions,
    ) {
        // The whole synopsis is measured with no line limit at the width the preview gets, and shown up to where its last
        // line ends, with one ellipsis of its own, so one that stops on AniList's "..." gets no second one (#765). A
        // clipped layout can't say where that is: on a device its last line holds all the text left over. Measured again
        // whenever the width changes, as it can while the screen comes in.
        var preview by remember(story) { mutableStateOf<SynopsisPreview?>(null) }
        val measurer = rememberTextMeasurer()
        Text(
            text = preview?.text ?: story,
            // Whole lines, so three of them make the box the design's height.
            style = NeoTheme.typography.body.copy(lineHeightStyle = FullLine),
            maxLines = SYNOPSIS_PREVIEW_LINES,
            // The box keeps its height when the preview stops at the end of a paragraph.
            minLines = SYNOPSIS_PREVIEW_LINES,
            // Should the preview itself not fit, the layout still ends it with an ellipsis.
            overflow = if (preview == null) TextOverflow.Clip else TextOverflow.Ellipsis,
            onTextLayout = { layout ->
                val input = layout.layoutInput
                val width = input.constraints.maxWidth
                if (preview?.width != width) {
                    val whole = measurer.measure(story, input.style, constraints = Constraints(maxWidth = width))
                    val text =
                        if (whole.lineCount <= SYNOPSIS_PREVIEW_LINES) {
                            story
                        } else {
                            previewText(story.substring(0, whole.getLineEnd(SYNOPSIS_PREVIEW_LINES - 1)))
                        }
                    preview = SynopsisPreview(width, text)
                }
            },
            modifier = Modifier.padding(horizontal = dimensions.space4, vertical = dimensions.space3),
        )
    }
}

/**
 * Format, release and studio, side by side, then past a thin line AniList's, MAL's and IMDb's logos with their ratings
 * beside them. Any that isn't known is left out. A film's Rotten Tomatoes sits by the star instead.
 */
@Composable
private fun Facts(
    details: AnimeDetails,
    ratings: Ratings,
    modifier: Modifier = Modifier,
) {
    val card = details.card
    val facts =
        listOfNotNull(
            card.formatName()?.let { R.string.details_fact_format to it },
            card.seasonName()?.let { R.string.details_fact_released to it },
            details.studios
                .take(2)
                .joinToString(", ")
                .ifEmpty { null }
                ?.let { R.string.details_fact_studio to it },
        )
    val sites =
        listOfNotNull(
            ratings.aniList?.let { Triple(R.string.rating_anilist, R.drawable.rating_anilist, it) },
            ratings.mal?.let { Triple(R.string.rating_mal, R.drawable.rating_mal, it) },
            ratings.imdb?.let { Triple(R.string.rating_imdb, R.drawable.rating_imdb, it) },
        )
    Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(NeoTheme.dimensions.space8)) {
        for ((label, value) in facts) {
            Column {
                Text(text = stringResource(label), style = NeoTheme.typography.caption, color = NeoTheme.colors.textFaint)
                Text(text = value, style = NeoTheme.typography.label, color = NeoTheme.colors.paper)
            }
        }
        if (sites.isNotEmpty()) {
            if (facts.isNotEmpty()) Box(Modifier.width(1.dp).fillMaxHeight().background(NeoTheme.colors.paper.copy(alpha = RULE)))
            Row(
                Modifier.align(Alignment.CenterVertically).testTag(DETAILS_RATINGS_TAG),
                horizontalArrangement = Arrangement.spacedBy(RatingsGap),
                // Logos differ in height, so each site is centred and every score sits on the same line.
                verticalAlignment = Alignment.CenterVertically,
            ) {
                for ((site, logo, rating) in sites) SiteRating(site, logo, rating)
            }
        }
    }
}

/** One site's logo with its rating out of 10 beside it. Each logo keeps its own shape, centred on the score. */
@Composable
private fun SiteRating(
    site: Int,
    logo: Int,
    rating: Int,
) {
    val name = stringResource(site)
    val score = scoreOutOfTen(rating).orEmpty()
    val description = stringResource(R.string.details_site_rating, name, score)
    Row(
        modifier = Modifier.testTag(ratingTag(name)).clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(NeoTheme.dimensions.space2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(logo), contentDescription = null)
        Text(text = score, style = NeoTheme.typography.label, color = NeoTheme.colors.paper)
    }
}

// The line between the facts and the ratings, and the space between sites.
private const val RULE = 0.24f
private val RatingsGap = 20.dp

/** Sits the title block's bottom [HeroGap] above the tabs. A tall title grows up the screen. */
private fun Modifier.onTheTabs() = height(OverviewTop - HeroGap).wrapContentHeight(Alignment.Bottom, unbounded = true)

/** Placeholders where the title block, the Overview tab, the synopsis and the facts will be, sized as in the design. */
@Composable
private fun LoadingPage(modifier: Modifier = Modifier) {
    val dimensions = NeoTheme.dimensions
    Box(modifier.fillMaxSize().testTag(DETAILS_LOADING_TAG)) {
        Column(Modifier.onTheTabs(), verticalArrangement = Arrangement.spacedBy(dimensions.space3)) {
            Skeleton(110.dp, 16.dp)
            Skeleton(300.dp, 34.dp)
            Skeleton(210.dp, 16.dp)
        }
        Column(Modifier.padding(top = OverviewTop), verticalArrangement = Arrangement.spacedBy(dimensions.space3)) {
            Skeleton(92.dp, 28.dp, CircleShape)
            Skeleton(500.dp, 14.dp)
            Skeleton(480.dp, 14.dp)
            Skeleton(300.dp, 14.dp)
            Row(Modifier.padding(top = dimensions.space1), horizontalArrangement = Arrangement.spacedBy(dimensions.space8)) {
                Skeleton(60.dp, 32.dp)
                Skeleton(90.dp, 32.dp)
                Skeleton(120.dp, 32.dp)
                Skeleton(50.dp, 32.dp)
            }
        }
    }
}

@Composable
private fun Skeleton(
    width: Dp,
    height: Dp,
    shape: Shape = RoundedCornerShape(6.dp),
) = Box(Modifier.size(width, height).background(NeoTheme.colors.surfaceRaised, shape))

/**
 * The show's art, faded in once it's known. As on the spotlight, it fades into ink on the left and from just above the
 * Overview tab down, so the art shows at the top right. [lifted] dims all of it while the page is lifted, from 0 to 1,
 * since the synopsis then sits high over the art.
 */
@Composable
private fun Backdrop(
    art: String?,
    lifted: () -> Float,
) {
    val ink = NeoTheme.colors.ink
    val dimensions = NeoTheme.dimensions
    Crossfade(
        targetState = art,
        animationSpec = tween(dimensions.durationBackdropMillis, easing = dimensions.easeStandard),
        label = "art",
    ) {
        AsyncImage(
            model = it,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
    Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(*AcrossStops.inInk(ink))))
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(*DownStops.inInk(ink))))
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = lifted() }.background(ink.copy(alpha = LIFTED_DIM)))
}

private fun List<Pair<Float, Float>>.inInk(ink: Color) = map { (at, alpha) -> at to ink.copy(alpha = alpha) }.toTypedArray()

// From the design: ink over the backdrop from the left edge to the right, the same as the spotlight's.
private val AcrossStops = listOf(0f to 0.88f, 0.34f to 0.7f, 0.55f to 0.42f, 0.8f to 0f, 1f to 0f)

// From the design: ink from the top down. Clear above 280 dp, 0.85 by the facts at 415 dp, and solid at the bottom, under
// the synopsis.
private val DownStops = listOf(0f to 0f, 280f / 540 to 0f, 415f / 540 to 0.85f, 1f to 1f)

// Lifted, the synopsis and facts sit at the top of the screen, over the clearest part of the art.
private const val LIFTED_DIM = 0.85f

/** The ink's alpha over the backdrop [across] the screen, from 0 at the left edge to 1 at the right. */
internal fun detailsDimAcross(across: Float) = AcrossStops.alphaAt(across)

/** The ink's alpha over the backdrop [down] the screen, from 0 at the top to 1 at the bottom. */
internal fun detailsDimDown(down: Float) = DownStops.alphaAt(down)

private fun List<Pair<Float, Float>>.alphaAt(at: Float): Float {
    val (start, end) = zipWithNext().first { (_, end) -> at <= end.first }
    return start.second + (end.second - start.second) * (at - start.first) / (end.first - start.first)
}

/** How an anime is related to the show on Details, in words, such as "Sequel". */
internal val relationNames =
    mapOf(
        Relation.PARENT to R.string.details_relation_parent,
        Relation.PREQUEL to R.string.details_relation_prequel,
        Relation.SEQUEL to R.string.details_relation_sequel,
        Relation.SIDE_STORY to R.string.details_relation_side_story,
        Relation.SPIN_OFF to R.string.details_relation_spin_off,
    )

/** Such as "Fall 2026", or just the year when AniList doesn't give the season. */
@Composable
private fun AnimeCard.seasonName(): String? {
    val year = seasonYear ?: return null
    return seasonNames[season]?.let { stringResource(it, year) } ?: year.toString()
}

// The synopsis preview's text for the width it was measured at.
private data class SynopsisPreview(
    val width: Int,
    val text: String,
)
