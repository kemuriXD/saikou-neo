package ani.saikou.neo.tv.details

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.ListButtonState
import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.catalogue.AniZipEpisode
import ani.saikou.neo.shared.catalogue.AnimeSeason
import ani.saikou.neo.shared.catalogue.Relation
import ani.saikou.neo.shared.details.DetailsSection
import ani.saikou.neo.shared.details.DetailsState
import ani.saikou.neo.shared.details.EpisodeMark
import ani.saikou.neo.shared.details.markFor
import ani.saikou.neo.shared.details.nextEntry
import ani.saikou.neo.shared.details.sections
import ani.saikou.neo.shared.home.PickUp
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.displayTitle
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.FocusMemory
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoButtonRow
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.RememberFocus
import ani.saikou.neo.tv.ui.ReportThisButton
import ani.saikou.neo.tv.ui.SavedSign
import ani.saikou.neo.tv.ui.StatusChipEnd
import ani.saikou.neo.tv.ui.StatusChipTop
import ani.saikou.neo.tv.ui.YourListPanel

internal const val DETAILS_STORY_TAG = "details-story"
internal const val DETAILS_META_TAG = "details-meta"
internal const val DETAILS_HERO_TAG = "details-hero"
internal const val DETAILS_LOADING_TAG = "details-loading"
internal const val DETAILS_OVERVIEW_TAB_TAG = "details-tab-overview"
internal const val DETAILS_COMPACT_TITLE_TAG = "details-compact-title"
internal const val DETAILS_HEADER_TAG = "details-header"
internal const val DETAILS_HEADER_LOGO_TAG = "details-header-logo"
internal const val DETAILS_TITLE_TAG = "details-title"
internal const val DETAILS_LOGO_TAG = "details-logo"
internal const val DETAILS_MAIN_BUTTON_TAG = "details-main-button"
internal const val DETAILS_RATINGS_TAG = "details-ratings"
internal const val DETAILS_STREAMS_CRUMB_TAG = "details-streams-crumb"

/** One site's rating in the facts, by the site's name, such as "IMDb". */
internal fun ratingTag(site: String) = "details-rating-$site"

// From the design: the tabs rest 318 dp down with the title block 16 dp above them, however tall the title is. Focus on
// the tabs or under them lifts the page, and the tabs then sit under a small logo.
private val TabsTop = 318.dp
private val LiftedTabsTop = 84.dp
private val HeroGap = 16.dp
private val HeroWidth = 440.dp
private val HeaderTop = 25.dp
private val HeaderEnd = 48.dp

// From the design: the streams' breadcrumb takes the tabs' place, with the page 18 dp under it.
private val StreamsCrumbHeight = 34.dp
private val StreamsGap = 18.dp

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
    val shownList = list as? ListButtonState.Shown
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
                shownList != null -> listFocus.requestFocus()
                else -> tabFocus.requestFocus()
            }
        }
    }
    // Down in a section, Back first brings the page back to the top. Back again leaves Details.
    BackHandler(enabled = lifted && !reading) {
        when {
            hasEpisodes -> mainFocus
            shownList != null -> listFocus
            else -> tabFocus
        }.requestFocus()
        lifted = false
    }
    // Registered after the one above, so it comes first.
    BackHandler(enabled = streamsFor != null) { streamsFor = null }
    LaunchedEffect(streamsFor) { if (streamsFor == null && picked != null) pickedFocus.requestFocus() }
    val dimensions = NeoTheme.dimensions
    // Without a button over the tabs, focus starts on them, and only going under them lifts the page.
    val heroTakesFocus = hasEpisodes || shownList != null
    // Lifted, a section has the rest of the screen under the tabs.
    val screenHeight =
        with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.height
                .toDp()
        }
    val sectionRoom = (screenHeight - LiftedTabsTop - TabsAboveSection).coerceAtLeast(0.dp)
    val raised by animateFloatAsState(
        targetValue = if (lifted) 1f else 0f,
        animationSpec = tween(dimensions.durationBackdropMillis, easing = dimensions.easeStandard),
        label = "lift",
    )
    Box(modifier.fillMaxSize().background(NeoTheme.colors.bgBase)) {
        DetailsBackdrop(loaded?.backdrop) { raised }
        val margin = Modifier.padding(start = dimensions.contentStart)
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
                        .offset { IntOffset(0, ((LiftedTabsTop - TabsTop) * raised).roundToPx()) }
                        .focusProperties { onEnter = { if (streamsFor != null && streams != null) streamsFocus.requestFocus() } }
                        .focusGroup(),
                ) {
                    Hero(
                        state = state,
                        // The main button plays, asking first where to pick up if AniList and this TV disagree. Without
                        // any episodes, there's nothing for it to do.
                        onMain =
                            if (hasEpisodes) {
                                { if (state.pickUp is PickUp.Ask) asking = true else onPlay() }
                            } else {
                                null
                            },
                        mainFocus = mainFocus,
                        list = shownList,
                        listFocus = listFocus,
                        onList = { listing = true },
                        modifier =
                            margin
                                .width(HeroWidth)
                                .onTheTabs()
                                .onFocusChanged { if (it.hasFocus) lifted = false }
                                .graphicsLayer { alpha = 1f - raised },
                    )
                    val sections = state.sections
                    DetailsSections(
                        sections = sections,
                        selected = { section.takeIf { it in sections } ?: sections.first() },
                        onSelect = { section = it },
                        // Only focus going back over the tabs lowers the page, so a panel, the sidebar or another screen
                        // can take it meanwhile.
                        onInside = { inTabs -> lifted = heroTakesFocus || !inTabs },
                        // Measured at full height, so it runs past the bottom of the screen until the page lifts.
                        modifier =
                            margin
                                .padding(top = TabsTop)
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
                                    list = shownList,
                                    lifted = { raised },
                                    onTop = !lifted,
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
                                            state.details.nextEntry()?.let { onOpen(it.id) }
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
                                    onOpen = onOpen,
                                )
                            }

                            DetailsSection.RECOMMENDATIONS -> {
                                PosterRowSection(
                                    cards = state.details.recommendations,
                                    onOpen = onOpen,
                                    seeMore =
                                        if (state.details.moreRecommendations) {
                                            onRecommendations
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
                        margin.padding(top = TabsTop + (LiftedTabsTop - TabsTop) * raised),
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
        val listed = shownList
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

/** Sits the title block's bottom [HeroGap] above the tabs. A tall title grows up the screen. */
private fun Modifier.onTheTabs() = height(TabsTop - HeroGap).wrapContentHeight(Alignment.Bottom, unbounded = true)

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
        Column(Modifier.padding(top = TabsTop), verticalArrangement = Arrangement.spacedBy(dimensions.space3)) {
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

/** How an anime is related to the show on Details, in words, such as "Sequel". */
internal val relationNames =
    mapOf(
        Relation.PARENT to R.string.details_relation_parent,
        Relation.PREQUEL to R.string.details_relation_prequel,
        Relation.SEQUEL to R.string.details_relation_sequel,
        Relation.SIDE_STORY to R.string.details_relation_side_story,
        Relation.SPIN_OFF to R.string.details_relation_spin_off,
    )
