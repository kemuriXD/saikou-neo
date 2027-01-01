package ani.saikou.neo.tv.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.ListButtonState
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.home.FeaturedReason
import ani.saikou.neo.shared.home.Logo
import ani.saikou.neo.shared.home.Spotlight
import ani.saikou.neo.shared.home.WatchProgress
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.theme.unlessMovingLess
import ani.saikou.neo.tv.ui.ListButton
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoButtonRow
import ani.saikou.neo.tv.ui.NeoIconButton
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.ShowMeta
import ani.saikou.neo.tv.ui.ShowTitle
import ani.saikou.neo.tv.ui.outerGlow
import kotlinx.coroutines.delay
import java.util.Calendar

internal const val SPOTLIGHT_TAG = "spotlight"
internal const val SPOTLIGHT_TITLE_TAG = "spotlight-title"
internal const val SPOTLIGHT_LOGO_TAG = "spotlight-logo"
internal const val SPOTLIGHT_META_TAG = "spotlight-meta"
internal const val SPOTLIGHT_PLAY_TAG = "spotlight-play"
internal const val SPOTLIGHT_DOTS_TAG = "spotlight-dots"
internal const val SPOTLIGHT_SYNOPSIS_TAG = "spotlight-synopsis"
internal const val SPOTLIGHT_REASON_TAG = "spotlight-reason"

// From the top: why the show is here, its logo, its facts, two lines of story, then the buttons.
private val ReasonGap = 12.dp
private val TitleGap = 12.dp
private val MetaGap = 10.dp
private val ButtonsGap = 20.dp
private val ReasonDot = 7.dp
private val SpotlightLogo = DpSize(344.dp, 68.dp)

// One bar for each show. The one on show is longer and fills up as its turn passes.
private val BarHeight = 4.dp
private val BarWidth = 14.dp
private val CurrentBarWidth = 40.dp
private val BarGap = 5.dp

// As many steps as the longer bar has pixels on a 1080p TV.
private const val BAR_STEPS = 80

private const val SYNOPSIS_LINES = 2
private val SynopsisWidth = 400.dp
private const val WEEK_DAYS = 7
private const val PLACEHOLDER_BARS = 7

// Logos are preloaded with the shows' art, but a slow one gets this long before the title shows in words instead.
private const val LOGO_WAIT_MILLIS = 1_000L
private const val TITLE_LINES = 2

// The old show's text goes, then the new one's lines come up one after the other.
private const val TEXT_OUT_MILLIS = 200
private const val TEXT_IN_MILLIS = 260
private const val LINE_DELAY_MILLIS = 40
private val LineRise = 12.dp

// Whole lines, so the title and story are exactly as tall as their lines.
private val FullLine = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

/**
 * The featured show's title, details and actions. The text sits on the buttons and fades from one show to the next,
 * while the buttons stay put, so focus never moves under the viewer. Down from any button goes to the [rows],
 * and Right from the last one to the [dots].
 * Until [spotlight] arrives, Play waits unseen, holding focus, then fades in with the show. With [progress] on the show,
 * Play offers to resume it. Signed in, the list button after Play shows the show's [list] status, and [onList]
 * opens the list panel for it.
 */
@Composable
internal fun SpotlightShow(
    spotlight: Spotlight?,
    progress: Map<Int, WatchProgress>,
    play: FocusRequester,
    dots: FocusRequester,
    rows: FocusRequester?,
    onOpen: (animeId: Int) -> Unit,
    list: (animeId: Int) -> ListButtonState,
    listFocus: FocusRequester,
    onList: (AnimeCard) -> Unit,
    modifier: Modifier = Modifier,
) {
    val show = spotlight?.show
    // Until the show is in, Play keeps focus, even if rows below have loaded. Down skips the dots, whose focus is easy
    // to miss (#449), and waits for a row with cards.
    val toRows =
        Modifier.focusProperties {
            down = rows.takeIf { spotlight != null } ?: FocusRequester.Cancel
            if (spotlight == null) right = FocusRequester.Cancel
        }
    val dimensions = NeoTheme.dimensions
    // Play's label changes as the new show's text comes in, not as the old one starts to fade.
    var labelShow by remember { mutableStateOf(show) }
    LaunchedEffect(show) {
        if (labelShow != null && show != null) delay(TEXT_OUT_MILLIS.toLong())
        labelShow = show
    }
    val distance = LineRise.unlessMovingLess()
    val rise = with(LocalDensity.current) { distance.roundToPx() }
    Column(modifier.testTag(SPOTLIGHT_TAG)) {
        AnimatedContent(
            targetState = show,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = { EnterTransition.None togetherWith fadeOut(tween(TEXT_OUT_MILLIS)) using null },
            label = "show",
        ) { shown ->
            if (spotlight == null || shown == null) return@AnimatedContent

            // Each line comes up into its place a little after the one above it.
            fun line(index: Int): Modifier {
                val delay = TEXT_OUT_MILLIS + index * LINE_DELAY_MILLIS
                return Modifier.animateEnterExit(
                    fadeIn(tween(TEXT_IN_MILLIS, delay)) +
                        slideInVertically(tween(TEXT_IN_MILLIS, delay, dimensions.easeStandard)) { rise },
                    ExitTransition.None,
                )
            }
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Bottom) {
                spotlight.reasons[shown.id]?.let { reason ->
                    Row(
                        line(0).padding(bottom = ReasonGap),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(ReasonDot).background(NeoTheme.colors.accentFill, CircleShape))
                        Text(
                            text = reason.text(),
                            style = NeoTheme.typography.labelLarge,
                            color = NeoTheme.colors.accentText,
                            modifier = Modifier.testTag(SPOTLIGHT_REASON_TAG),
                        )
                    }
                }
                Box(line(1)) { SpotlightTitle(shown.displayTitle(), spotlight.logo(shown.id)) }
                ShowMeta(shown, line(2).padding(top = TitleGap).testTag(SPOTLIGHT_META_TAG))
                spotlight.synopses[shown.id]?.let { story ->
                    Text(
                        text = story,
                        style = NeoTheme.typography.bodyLarge.copy(lineHeightStyle = FullLine),
                        color = NeoTheme.colors.textSecondary,
                        maxLines = SYNOPSIS_LINES,
                        overflow = TextOverflow.Ellipsis,
                        modifier = line(3).padding(top = MetaGap).testTag(SPOTLIGHT_SYNOPSIS_TAG).widthIn(max = SynopsisWidth),
                    )
                }
            }
        }
        // Play opens Details until there's a player. Until the show is in, it holds focus without showing.
        val buttonsShown by animateFloatAsState(if (show != null) 1f else 0f, tween(TEXT_IN_MILLIS, TEXT_OUT_MILLIS))
        val waiting = if (show == null) Modifier.semantics { hideFromAccessibility() } else Modifier
        NeoButtonRow(Modifier.padding(top = ButtonsGap).graphicsLayer { alpha = buttonsShown }) {
            // Focus grows it from its middle, so room for that keeps the gap to the next button.
            val density = LocalDensity.current
            val grows = dimensions.focusScale - 1
            var width by remember { mutableIntStateOf(0) }
            Box(Modifier.padding(end = with(density) { (width * grows / 2).toDp() })) {
                NeoButton(
                    text =
                        labelShow?.let { progress[it.id] }?.let { stringResource(R.string.home_resume, it.episode) }
                            ?: stringResource(R.string.home_play),
                    onClick = { show?.let { onOpen(it.id) } },
                    icon = NeoIcons.Play,
                    modifier =
                        toRows
                            .then(waiting)
                            .onSizeChanged { width = it.width }
                            .focusRequester(play)
                            .testTag(SPOTLIGHT_PLAY_TAG),
                )
            }
            if (show != null) {
                // It changes with Play's label, as the next show's text comes in.
                (labelShow?.let { list(it.id) } as? ListButtonState.Shown)?.let { listed ->
                    ListButton(listed, onClick = { onList(show) }, modifier = toRows.focusRequester(listFocus), iconOnly = true)
                }
                // Right goes on to the dots, the only way to them.
                NeoIconButton(
                    NeoIcons.Info,
                    stringResource(R.string.home_details),
                    onClick = { onOpen(show.id) },
                    modifier = toRows.focusProperties { right = dots },
                )
            }
        }
    }
}

/** What the line above the title says, such as "New episode Saturday" or "#2 trending". */
@Composable
private fun FeaturedReason.text(): String =
    when (this) {
        is FeaturedReason.NewEpisode -> {
            val now = Calendar.getInstance()
            when (daysUntil(airingAtEpochSeconds, now)) {
                0 -> {
                    stringResource(R.string.home_reason_episode_today)
                }

                1 -> {
                    stringResource(R.string.home_reason_episode_tomorrow)
                }

                else -> {
                    val airing = (now.clone() as Calendar).apply { timeInMillis = airingAtEpochSeconds * 1000 }
                    val day = airing.getDisplayName(Calendar.DAY_OF_WEEK, Calendar.LONG, LocalConfiguration.current.locales[0])
                    stringResource(R.string.home_reason_episode_day, day.orEmpty())
                }
            }
        }

        is FeaturedReason.HighestRated -> {
            stringResource(R.string.home_reason_highest_rated, rank)
        }

        is FeaturedReason.Trending -> {
            stringResource(R.string.home_reason_trending, rank)
        }
    }

/**
 * How many days after [now]'s date, in its time zone, an episode out at [airingAtEpochSeconds] airs. Episodes are at
 * most a week away, so anything later counts as 8. Calendar rather than java.time, which older Fire TVs don't have.
 */
internal fun daysUntil(
    airingAtEpochSeconds: Long,
    now: Calendar,
): Int {
    val airing = (now.clone() as Calendar).apply { timeInMillis = airingAtEpochSeconds * 1000 }
    val day = now.clone() as Calendar
    var days = 0
    while (days <= WEEK_DAYS &&
        (day.get(Calendar.YEAR) != airing.get(Calendar.YEAR) || day.get(Calendar.DAY_OF_YEAR) != airing.get(Calendar.DAY_OF_YEAR))
    ) {
        day.add(Calendar.DAY_OF_YEAR, 1)
        days++
    }
    return days
}

/** The show's logo, or its title in words when there's no logo or it won't load. */
@Composable
private fun SpotlightTitle(
    title: String,
    logo: Logo,
) {
    ShowTitle(
        title = title,
        logo = logo,
        logoTag = SPOTLIGHT_LOGO_TAG,
        waitMillis = LOGO_WAIT_MILLIS,
        // Logos are preloaded, so an empty box keeps the place for one that's on its way.
        placeholder = { Box(Modifier.size(SpotlightLogo)) },
        box = SpotlightLogo,
    ) {
        Text(
            text = title,
            style = NeoTheme.typography.headline.copy(lineHeightStyle = FullLine),
            color = NeoTheme.colors.textPrimary,
            maxLines = TITLE_LINES,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag(SPOTLIGHT_TITLE_TAG),
        )
    }
}

/** Pulsing shapes in the place of the first show's text and its buttons until it's in. */
@Composable
internal fun BoxScope.SpotlightPlaceholder() {
    PlaceholderLines.forEach { (place, size) ->
        Skeleton(size.width, size.height, Modifier.padding(start = NeoTheme.dimensions.contentStart, top = place))
    }
    Row(
        Modifier.padding(start = NeoTheme.dimensions.contentStart, top = PlaceholderButtons),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Skeleton(136.dp, 44.dp, radius = 22.dp)
        Skeleton(44.dp, 44.dp, radius = 22.dp)
    }
}

/** Pulsing shapes in the place of the spotlight's bars. */
@Composable
internal fun SpotlightBarsPlaceholder(modifier: Modifier = Modifier) {
    Row(modifier.padding(BarsPadding), horizontalArrangement = Arrangement.spacedBy(BarGap)) {
        repeat(PLACEHOLDER_BARS) { Skeleton(if (it == 0) CurrentBarWidth else BarWidth, BarHeight, radius = BarHeight / 2) }
    }
}

// From the top of the screen: the reason, the logo, the facts and two lines of story.
private val PlaceholderLines =
    listOf(
        76.dp to DpSize(130.dp, 16.dp),
        104.dp to DpSize(330.dp, 52.dp),
        170.dp to DpSize(260.dp, 16.dp),
        200.dp to DpSize(390.dp, 14.dp),
        222.dp to DpSize(320.dp, 14.dp),
    )
private val PlaceholderButtons = 256.dp

// Room round the bars for the shape that shows they have focus.
internal val BarsPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)

/**
 * One bar per featured show, the one on show filling up while the spotlight is [moving] and full once it isn't. Focused,
 * Left and Right change the show; Up goes back to [play] and Down to the [rows].
 */
@Composable
internal fun SpotlightDots(
    spotlight: Spotlight,
    dots: FocusRequester,
    play: FocusRequester,
    rows: FocusRequester?,
    onPick: (index: Int) -> Unit,
    moving: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    val interactions = remember { MutableInteractionSource() }
    val turn = rememberTurn(spotlight.index, moving, BAR_STEPS)
    val focused by interactions.collectIsFocusedAsState()
    val label = stringResource(R.string.home_featured_shows)
    val position =
        stringResource(R.string.home_featured_position, spotlight.index + 1, spotlight.shows.size, spotlight.show.displayTitle())
    Row(
        modifier
            .testTag(SPOTLIGHT_DOTS_TAG)
            .outerGlow(if (focused) colors.lift else Color.Transparent, dimensions.glowFocus, BarHeight * 3)
            .background(if (focused) colors.glassHigh else Color.Transparent, CircleShape)
            .semantics {
                contentDescription = label
                stateDescription = position
            }.focusRequester(dots)
            .focusProperties {
                up = play
                rows?.let { down = it }
            }
            // Left and Right stay on the dots, even at the first and last show.
            .onKeyEvent { event ->
                val step =
                    when (event.key) {
                        Key.DirectionLeft -> -1
                        Key.DirectionRight -> 1
                        else -> return@onKeyEvent false
                    }
                val index = spotlight.index + step
                if (event.type == KeyEventType.KeyDown && index in spotlight.shows.indices) onPick(index)
                true
            }.focusable(interactionSource = interactions)
            .padding(BarsPadding),
        horizontalArrangement = Arrangement.spacedBy(BarGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        spotlight.shows.indices.forEach { index ->
            val current = index == spotlight.index
            val width by animateDpAsState(
                targetValue = if (current) CurrentBarWidth else BarWidth,
                animationSpec = tween(dimensions.durationIndicatorMillis, easing = dimensions.easeStandard),
                label = "bar",
            )
            val track = colors.glassHigh
            val fill = colors.textPrimary
            Box(
                Modifier.size(width, BarHeight).drawBehind {
                    val round = CornerRadius(size.height / 2)
                    drawRoundRect(track, cornerRadius = round)
                    val filled =
                        size.width *
                            if (!current) {
                                0f
                            } else if (moving) {
                                turn.floatValue
                            } else {
                                1f
                            }
                    // Never shorter than its round ends.
                    if (current) drawRoundRect(fill, size = size.copy(width = filled.coerceAtLeast(size.height)), cornerRadius = round)
                },
            )
        }
    }
}
