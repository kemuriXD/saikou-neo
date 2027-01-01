package ani.saikou.neo.tv.schedule

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selectableGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.SelectableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AirType
import ani.saikou.neo.shared.catalogue.LoadProblem
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.shared.schedule.AirsWhen
import ani.saikou.neo.shared.schedule.DeviceScheduleZone
import ani.saikou.neo.shared.schedule.RowStatus
import ani.saikou.neo.shared.schedule.ScheduleDay
import ani.saikou.neo.shared.schedule.ScheduleEvent
import ani.saikou.neo.shared.schedule.ScheduleFilter
import ani.saikou.neo.shared.schedule.ScheduleRow
import ani.saikou.neo.shared.schedule.ScheduleState
import ani.saikou.neo.shared.schedule.ScheduleZone
import ani.saikou.neo.shared.schedule.nextEpisode
import ani.saikou.neo.shared.schedule.nowIndex
import ani.saikou.neo.shared.schedule.status
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.home.AmbientBackdrop
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.theme.WindowScrolling
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoMessage
import ani.saikou.neo.tv.ui.NeoTab
import ani.saikou.neo.tv.ui.RememberFocus
import ani.saikou.neo.tv.ui.ReportThisButton
import ani.saikou.neo.tv.ui.focusLift
import ani.saikou.neo.tv.ui.placeholder
import ani.saikou.neo.tv.ui.popularArt
import ani.saikou.neo.tv.ui.rememberPulse
import ani.saikou.neo.tv.ui.remembersFocus
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Instant

internal const val SCHEDULE_NOW_TAG = "schedule-now"
internal const val SCHEDULE_LOADING_TAG = "schedule-loading"

internal fun dayTag(index: Int) = "schedule-day-$index"

internal fun filterTag(filter: ScheduleFilter) = "schedule-filter-${filter.name}"

internal fun rowTag(row: ScheduleRow) = "schedule-row-${row.route}-${row.episodeNumber}-${row.release}"

// From the design: the title and the toggle, the days, then the rows.
private val TitleTop = 36.dp
private val ToggleTop = 34.dp
private val ToggleHeight = 34.dp
private val TogglePadding = 16.dp
private val ToggleGap = 4.dp
private val DaysTop = 88.dp
private val DayWidth = 107.dp
private val DayHeight = 64.dp
private val DayGap = 8.dp
private val RowsGap = 24.dp
private val MessageGap = 44.dp
private val RowGap = 8.dp
private val RowHeight = 79.dp

// The next episode still fits on the screen under this many that have aired and the line for the time it is.
private const val AIRED_ROWS_THAT_FIT = 2
private val RowStart = 10.dp
private val TimeWidth = 68.dp
private val TimeWidth12Hour = 88.dp
private val SlotGap = 18.dp
private val ThumbWidth = 112.dp
private val ThumbHeight = 63.dp
private val ThumbRadius = 10.dp
private val PillHeight = 31.dp
private val NowHeight = 38.dp
private val ToastBottom = 32.dp

// The episode number sits in the thumbnail's lower right, cut off by its edges.
private val ThumbNumberX = 50.dp
private val ThumbNumberY = 29.dp
private const val THUMB_NUMBER_ALPHA = 0.35f

// A focused row grows a little, as the design's focused slot does.
private const val ROW_FOCUS_SCALE = 1.02f

// How long focus rests on an episode before its art is behind the screen.
private const val ART_REST_MILLIS = 250L

// The loading rows fade out down the list.
private val LoadingAlphas = listOf(1f, 0.8f, 0.6f, 0.4f)

private const val TOAST_MILLIS = 4_000L
private const val MINUTE_MILLIS = 60_000L

/** What Schedule's parts call. */
data class ScheduleActions(
    val onSelectDay: (index: Int) -> Unit = {},
    val onFilter: (filter: ScheduleFilter) -> Unit = {},
    val onOpen: (row: ScheduleRow) -> Unit = {},
    val onRetry: () -> Unit = {},
    /** The [cantOpen] note has been shown long enough. */
    val onCantOpenShown: () -> Unit = {},
)

/**
 * Schedule: this week's episodes by day and air time, in the TV's time zone (ADR 0041). Moving along the days picks
 * each. A line marks the time it is between what has aired today and what hasn't.
 * Today opens on the next episode to air, so Up goes back through earlier ones and Down on to later ones.
 * Signed in, a toggle switches between your list and all shows. Selecting a row asks for its Details, and
 * [cantOpen] says when a show can't be opened. "Out now" and "in 2h" follow [clock], checked every minute.
 */
@Composable
fun ScheduleScreen(
    state: ScheduleState,
    modifier: Modifier = Modifier,
    actions: ScheduleActions = ScheduleActions(),
    cantOpen: ScheduleEvent.CantOpen? = null,
    clock: () -> Instant = { Clock.System.now() },
    /** The TV's time zone, for which day is today. */
    zone: ScheduleZone = remember { DeviceScheduleZone() },
) = RememberFocus { focus ->
    val colors = NeoTheme.colors
    var now by remember { mutableStateOf(clock()) }
    // A UI effect: the clock moves, the week doesn't need fetching again.
    LaunchedEffect(clock) {
        while (true) {
            now = clock()
            delay(MINUTE_MILLIS - now.toEpochMilliseconds() % MINUTE_MILLIS)
        }
    }
    val days = remember { List(7) { FocusRequester() } }
    val nowRow = remember { FocusRequester() }
    val ready = state as? ScheduleState.Ready
    // Today's list starts at the time it is, on the next episode to air, and focus starts there too.
    val startsAtNow = ready != null && ready.selectedDay == ready.today && ready.days[ready.today].rows.isNotEmpty()
    LaunchedEffect(ready != null) {
        if (ready != null) focus.restoreOr { if (startsAtNow) nowRow.requestFocus() else days[ready.selectedDay].requestFocus() }
    }

    // The art behind is the episode's that focus rests on, or the day's first one.
    var focused by remember { mutableStateOf<ScheduleRow?>(null) }
    val day = ready?.let { it.days[it.selectedDay] }
    val art = (focused?.takeIf { day != null && it in day.rows } ?: day?.rows?.firstOrNull { it.imageUrl != null })?.imageUrl
    var behind by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(art) {
        delay(ART_REST_MILLIS)
        if (art != null) behind = art
    }

    Box(modifier.fillMaxSize()) {
        // With no episodes to show, there's no show to take the art from.
        val nothing = state != ScheduleState.Loading && day?.rows.isNullOrEmpty()
        AmbientBackdrop(behind ?: if (nothing) popularArt() else null)
        Column(Modifier.fillMaxSize()) {
            Header(state, days, actions)
            when (state) {
                ScheduleState.Loading -> {
                    LoadingRows()
                }

                ScheduleState.NoToken -> {
                    Message(NeoIcons.Warning, stringResource(R.string.schedule_no_token), stringResource(R.string.schedule_no_token_body)) {
                        val report = remember { FocusRequester() }
                        // Builds that can't send reports have no button here.
                        LaunchedEffect(Unit) { val _ = runCatching { report.requestFocus() } }
                        ReportThisButton(ReportCategory.OTHER, Modifier.focusRequester(report))
                    }
                }

                is ScheduleState.Failed -> {
                    Message(
                        if (state.problem == LoadProblem.NO_NETWORK) NeoIcons.WifiOff else NeoIcons.Warning,
                        stringResource(R.string.schedule_failed),
                        stringResource(failedBody(state.problem)),
                    ) {
                        val retry = remember { FocusRequester() }
                        LaunchedEffect(Unit) { retry.requestFocus() }
                        NeoButton(
                            stringResource(R.string.schedule_try_again),
                            actions.onRetry,
                            Modifier.focusRequester(retry),
                            icon = NeoIcons.Reset,
                        )
                        ReportThisButton(ReportCategory.OTHER)
                    }
                }

                is ScheduleState.Ready -> {
                    Day(state, now, zone, nowRow, actions) { focused = it }
                }
            }
        }
        cantOpen?.let { Toast(it, actions.onCantOpenShown, Modifier.align(Alignment.BottomCenter)) }
    }
}

@Composable
private fun Header(
    state: ScheduleState,
    days: List<FocusRequester>,
    actions: ScheduleActions,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    val ready = state as? ScheduleState.Ready
    // As tall without the days, so a message is in the same place.
    Box(Modifier.fillMaxWidth().height(DaysTop + DayHeight).padding(start = dimensions.contentStart, end = dimensions.safeX)) {
        Text(
            stringResource(R.string.schedule_title),
            style = NeoTheme.typography.headline,
            color = colors.textPrimary,
            modifier = Modifier.padding(top = TitleTop),
        )
        if (ready != null) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(top = ToggleTop).height(ToggleHeight + ToggleGap * 2),
                contentAlignment = Alignment.CenterEnd,
            ) {
                val filter = ready.filter
                if (filter != null) {
                    Toggle(filter, actions.onFilter)
                } else {
                    Text(
                        stringResource(R.string.schedule_zone_signed_out),
                        style = NeoTheme.typography.caption,
                        color = colors.textTertiary,
                        maxLines = 1,
                    )
                }
            }
        }
        Box(Modifier.padding(top = DaysTop)) {
            when {
                ready != null -> DayTabs(ready, days, actions.onSelectDay)
                state == ScheduleState.Loading -> LoadingDays()
            }
        }
    }
}

/** Your list and All shows, with the one chosen filled. Up from the days lands on the chosen one. */
@Composable
private fun Toggle(
    chosen: ScheduleFilter,
    onFilter: (ScheduleFilter) -> Unit,
) {
    val chips = remember { ScheduleFilter.entries.associateWith { FocusRequester() } }
    Row(
        Modifier
            .background(NeoTheme.colors.glassLow, CircleShape)
            .padding(ToggleGap)
            .focusProperties {
                onEnter = {
                    if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Down) {
                        chips.getValue(chosen).requestFocus()
                    }
                }
            }.focusGroup()
            .semantics { selectableGroup() },
        horizontalArrangement = Arrangement.spacedBy(ToggleGap),
    ) {
        ScheduleFilter.entries.forEach { filter ->
            NeoTab(
                text = stringResource(if (filter == ScheduleFilter.YOUR_LIST) R.string.schedule_your_list else R.string.schedule_all_shows),
                selected = filter == chosen,
                onClick = { onFilter(filter) },
                modifier = Modifier.testTag(filterTag(filter)).focusRequester(chips.getValue(filter)),
                height = ToggleHeight,
                padding = TogglePadding,
                fontSize = 15.sp,
            )
        }
    }
}

/** Monday to Sunday. Focus picks a day, so moving along them shows each one's episodes. */
@Composable
private fun DayTabs(
    state: ScheduleState.Ready,
    days: List<FocusRequester>,
    onSelectDay: (Int) -> Unit,
) {
    Row(
        Modifier
            .focusProperties { onEnter = { days[state.selectedDay].requestFocus() } }
            .focusGroup()
            .semantics { selectableGroup() },
        horizontalArrangement = Arrangement.spacedBy(DayGap),
    ) {
        state.days.forEachIndexed { index, day ->
            DayTab(
                day,
                today = index == state.today,
                selected = index == state.selectedDay,
                onSelect = { onSelectDay(index) },
                modifier =
                    Modifier
                        .testTag(dayTag(index))
                        .focusRequester(days[index])
                        .remembersFocus(dayTag(index))
                        .onFocusChanged { if (it.isFocused && index != state.selectedDay) onSelectDay(index) },
            )
        }
    }
}

@Composable
private fun DayTab(
    day: ScheduleDay,
    today: Boolean,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val dimensions = NeoTheme.dimensions
    val typography = NeoTheme.typography
    val focusedGlow = focusLift()
    val shape = RoundedCornerShape(dimensions.radiusLg)
    val rest = if (today) colors.glassMid else colors.glassLow
    var focused by remember { mutableStateOf(false) }
    Surface(
        selected = selected,
        onClick = onSelect,
        modifier = modifier.size(DayWidth, DayHeight).onFocusChanged { focused = it.isFocused },
        shape = SelectableSurfaceDefaults.shape(shape),
        colors =
            SelectableSurfaceDefaults.colors(
                containerColor = rest,
                contentColor = colors.textPrimary,
                focusedContainerColor = colors.focusFill,
                focusedContentColor = colors.focusText,
                pressedContainerColor = colors.focusFill,
                pressedContentColor = colors.focusText,
                selectedContainerColor = if (today) rest else colors.glassHigh,
                selectedContentColor = colors.textPrimary,
                focusedSelectedContainerColor = colors.focusFill,
                focusedSelectedContentColor = colors.focusText,
                pressedSelectedContainerColor = colors.focusFill,
                pressedSelectedContentColor = colors.focusText,
            ),
        scale = SelectableSurfaceDefaults.scale(focusedScale = dimensions.focusScale, focusedSelectedScale = dimensions.focusScale),
        glow = SelectableSurfaceDefaults.glow(focusedGlow = focusedGlow, focusedSelectedGlow = focusedGlow),
    ) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (today) stringResource(R.string.schedule_today) else day.date.format("EEE"),
                    style = typography.captionStrong,
                    color =
                        when {
                            focused -> colors.focusText
                            today -> colors.accentText
                            else -> colors.textSecondary
                        },
                )
                Text(day.date.day.toString(), style = typography.labelLarge)
            }
            Text(
                if (day.rows.isEmpty()) {
                    stringResource(R.string.schedule_day_none)
                } else {
                    pluralStringResource(R.plurals.schedule_day_episodes, day.rows.size, day.rows.size)
                },
                style = typography.caption,
                color = if (focused) colors.focusTextMuted else colors.textTertiary,
            )
        }
    }
}

/** The picked day's rows, or a word on why it has none. */
@Composable
private fun Day(
    state: ScheduleState.Ready,
    now: Instant,
    zone: ScheduleZone,
    nowRow: FocusRequester,
    actions: ScheduleActions,
    onFocused: (ScheduleRow) -> Unit,
) {
    val dimensions = NeoTheme.dimensions
    val day = state.days[state.selectedDay]
    if (day.rows.isEmpty()) {
        val today = state.selectedDay == state.today
        val weekday = day.date.format("EEEE")
        if (state.filter == ScheduleFilter.YOUR_LIST) {
            Message(
                NeoIcons.Schedule,
                if (today) {
                    stringResource(R.string.schedule_nothing_yours_today)
                } else {
                    stringResource(R.string.schedule_nothing_yours_on, weekday)
                },
                nextOne(state, now, zone) ?: stringResource(R.string.schedule_nothing_yours_body),
            ) {
                NeoButton(
                    stringResource(R.string.schedule_see_all),
                    { actions.onFilter(ScheduleFilter.ALL_SHOWS) },
                    icon = NeoIcons.Episodes,
                )
            }
        } else {
            Message(
                NeoIcons.Schedule,
                if (today) stringResource(R.string.schedule_nothing_today) else stringResource(R.string.schedule_nothing_on, weekday),
                stringResource(R.string.schedule_nothing_body),
            )
        }
        return
    }
    // Today starts at the time it is, or at the top while that shows both; another day starts at the top. Each day keeps its own place.
    val start = if (state.selectedDay == state.today) day.nowIndex(now) else null
    // Where the line for the time it is goes: before the first episode still to air, or after them all.
    val line = start?.let { if (day.rows[it].airsAt > now) it else it + 1 }
    val firstRow = start?.takeIf { it > AIRED_ROWS_THAT_FIT } ?: 0
    val list = key(state.selectedDay) { rememberLazyListState(initialFirstVisibleItemIndex = firstRow) }
    // A focused row stops below the gap under the day tabs, and rows scrolled up into that gap fade out.
    WindowScrolling(leading = RowsGap, trailing = dimensions.safeY) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().fadeAtTheTop(RowsGap) { list.canScrollBackward },
            state = list,
            contentPadding =
                PaddingValues(start = dimensions.contentStart, end = dimensions.safeX, top = RowsGap, bottom = dimensions.safeY),
            verticalArrangement = Arrangement.spacedBy(RowGap),
        ) {
            day.rows.forEachIndexed { index, row ->
                if (index == line) item(key = SCHEDULE_NOW_TAG) { NowLine(now) }
                item(key = rowTag(row)) {
                    val modifier =
                        Modifier
                            .testTag(rowTag(row))
                            .remembersFocus(rowTag(row))
                            .onFocusChanged { if (it.isFocused) onFocused(row) }
                    Slot(
                        row,
                        now,
                        zone,
                        onOpen = { actions.onOpen(row) },
                        modifier = if (index == start) modifier.focusRequester(nowRow) else modifier,
                    )
                }
            }
            if (line == day.rows.size) item(key = SCHEDULE_NOW_TAG) { NowLine(now) }
        }
    }
}

/** "Your next one is Kaiju No. 8, today at 14:00.", or null when nothing on your list is still to air this week. */
@Composable
private fun nextOne(
    state: ScheduleState.Ready,
    now: Instant,
    zone: ScheduleZone,
): String? {
    val next = remember(state.days, now) { state.days.nextEpisode(now) } ?: return null
    val day = next.status(now, zone).release ?: return null
    return stringResource(R.string.schedule_next, next.title, airsWhen(day), next.airsAt.time(LocalContext.current))
}

/** The time it is, with a line across the list. */
@Composable
private fun NowLine(now: Instant) {
    val colors = NeoTheme.colors
    Row(
        Modifier.fillMaxWidth().height(NowHeight).testTag(SCHEDULE_NOW_TAG),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            stringResource(R.string.schedule_now, now.time(LocalContext.current)),
            style = NeoTheme.typography.captionStrong,
            color = colors.accentText,
            maxLines = 1,
        )
        Box(Modifier.weight(1f).height(2.dp).background(colors.accentFill, CircleShape))
    }
}

/** Fades what's drawn out across the top [height] to nothing at the edge, while [scrolled] says something is under it. */
private fun Modifier.fadeAtTheTop(
    height: Dp,
    scrolled: () -> Boolean,
) = graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        if (scrolled()) {
            drawRect(
                Brush.verticalGradient(0f to Color.Transparent, height.toPx() / size.height to Color.Black),
                blendMode = BlendMode.DstIn,
            )
        }
    }

/** One episode: its time, its art and title, which releases there are and when it's out. */
@Composable
private fun Slot(
    row: ScheduleRow,
    now: Instant,
    zone: ScheduleZone,
    onOpen: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val context = LocalContext.current
    val status = row.status(now, zone)
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    val muted = if (focused) colors.focusTextMuted else colors.textTertiary
    Surface(
        onClick = onOpen,
        modifier = modifier.fillMaxWidth().height(RowHeight),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(NeoTheme.dimensions.radiusLg)),
        colors =
            ClickableSurfaceDefaults.colors(
                containerColor = colors.glassLow,
                contentColor = colors.textPrimary,
                focusedContainerColor = colors.focusFill,
                focusedContentColor = colors.focusText,
                pressedContainerColor = colors.focusFill,
                pressedContentColor = colors.focusText,
            ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = ROW_FOCUS_SCALE),
        glow = ClickableSurfaceDefaults.glow(focusedGlow = focusLift()),
        interactionSource = interactions,
    ) {
        Row(Modifier.fillMaxSize().padding(start = RowStart, end = SlotGap), verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.airsAt.time(context),
                style = typography.labelLarge,
                color = if (focused) colors.focusText else colors.textSecondary,
                maxLines = 1,
                modifier = Modifier.width(if (DateFormat.is24HourFormat(context)) TimeWidth else TimeWidth12Hour),
            )
            Thumb(row)
            Column(Modifier.weight(1f).padding(horizontal = SlotGap), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(row.title, style = typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                row.episodeNumber?.let {
                    Text(
                        stringResource(R.string.schedule_episode, it),
                        style = typography.caption,
                        color = if (focused) colors.focusTextMuted else colors.textSecondary,
                        maxLines = 1,
                    )
                }
            }
            Text(releases(row, status), style = typography.caption, color = muted, maxLines = 1)
            WhenPill(status, focused, Modifier.padding(start = SlotGap))
        }
    }
}

/** "Out now", "in 4 h 40 min" or "Delayed". Nothing for an episode more than a day away, as the day picked says when. */
@Composable
private fun WhenPill(
    status: RowStatus,
    focused: Boolean,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val left = status.left
    val text =
        when {
            status.delayed -> {
                stringResource(R.string.schedule_delayed)
            }

            status.outNow -> {
                stringResource(R.string.schedule_out_now)
            }

            left == null -> {
                return
            }

            left.inWholeHours > 0 -> {
                stringResource(
                    R.string.schedule_in_hours,
                    left.inWholeHours.toInt(),
                    (left.inWholeMinutes % 60).toInt(),
                )
            }

            else -> {
                stringResource(R.string.schedule_in_minutes, left.inWholeMinutes.toInt().coerceAtLeast(1))
            }
        }
    Row(
        modifier
            .height(PillHeight)
            .background(if (focused) colors.focusSoft else colors.glassMid, CircleShape)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (status.outNow) {
            Icon(
                NeoIcons.Play,
                contentDescription = null,
                tint = if (focused) colors.focusText else colors.accentText,
                modifier = Modifier.size(12.dp),
            )
        }
        Text(text, style = NeoTheme.typography.captionStrong, maxLines = 1)
    }
}

/** The show's art, or the episode number over its corner when there's none. */
@Composable
private fun Thumb(row: ScheduleRow) {
    val colors = NeoTheme.colors
    Box(Modifier.size(ThumbWidth, ThumbHeight).clip(RoundedCornerShape(ThumbRadius)).background(colors.bgHigh)) {
        row.imageUrl?.let {
            AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        // Over real art the number is noise, and the line beside it says it anyway.
        row.episodeNumber?.takeIf { row.imageUrl == null }?.let {
            Text(
                "%02d".format(it),
                style = NeoTheme.typography.display.copy(fontSize = 48.sp, lineHeight = 48.sp, letterSpacing = 0.sp),
                color = colors.textPrimary.copy(alpha = THUMB_NUMBER_ALPHA),
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.offset(ThumbNumberX, ThumbNumberY).wrapContentSize(Alignment.TopStart, unbounded = true),
            )
        }
    }
}

/** Which releases there are: "Sub", "Sub and Dub" when they come together, or "Sub, Dub Friday". */
@Composable
private fun releases(
    row: ScheduleRow,
    status: RowStatus,
): String {
    val release =
        stringResource(
            when (row.release) {
                AirType.SUB -> R.string.schedule_sub
                AirType.RAW -> R.string.schedule_raw
                AirType.DUB -> R.string.schedule_dub
            },
        )
    val dub = status.dub ?: return release
    val together = status.sameDay || (status.outNow && dub == AirsWhen.OutNow)
    return if (together) {
        stringResource(R.string.schedule_and_dub, release)
    } else {
        stringResource(R.string.schedule_dub_on, release, airsWhen(dub))
    }
}

/** "out now", "today", "tomorrow" or a weekday, such as "Friday". */
@Composable
private fun airsWhen(at: AirsWhen): String =
    when (at) {
        AirsWhen.OutNow -> stringResource(R.string.schedule_airs_out_now)
        AirsWhen.Today -> stringResource(R.string.schedule_airs_today)
        AirsWhen.Tomorrow -> stringResource(R.string.schedule_airs_tomorrow)
        is AirsWhen.On -> at.at.format("EEEE")
    }

/** What there is in place of the rows: [NeoMessage] with any buttons, where the rows would be. */
@Composable
private fun Message(
    icon: ImageVector,
    title: String,
    body: String,
    buttons: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = NeoTheme.colors
    NeoMessage(
        icon,
        title,
        body,
        Modifier.padding(start = NeoTheme.dimensions.contentStart, top = MessageGap),
        tint = if (icon == NeoIcons.Schedule) colors.textPrimary else colors.warning,
        actions = buttons ?: {},
    )
}

private fun failedBody(problem: LoadProblem) =
    when (problem) {
        LoadProblem.NO_NETWORK -> R.string.schedule_failed_network
        LoadProblem.RATE_LIMITED -> R.string.schedule_failed_busy
        LoadProblem.OTHER -> R.string.schedule_failed_other
    }

/** Seven empty days while the week loads. */
@Composable
private fun LoadingDays() {
    val pulse = rememberPulse()
    Row(horizontalArrangement = Arrangement.spacedBy(DayGap)) {
        repeat(7) {
            Box(
                Modifier
                    .size(
                        DayWidth,
                        DayHeight,
                    ).placeholder(NeoTheme.colors.bgHigh, RoundedCornerShape(NeoTheme.dimensions.radiusLg), pulse),
            )
        }
    }
}

/** Pulsing rows where the episodes will be, past the time column, fading down the list. */
@Composable
private fun LoadingRows() {
    val dimensions = NeoTheme.dimensions
    val fill = NeoTheme.colors.glassMid
    val pulse = rememberPulse()
    Column(
        Modifier
            .testTag(SCHEDULE_LOADING_TAG)
            .padding(start = dimensions.contentStart, end = dimensions.safeX, top = RowsGap),
        verticalArrangement = Arrangement.spacedBy(RowGap),
    ) {
        LoadingAlphas.forEach { alpha ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(RowHeight)
                    .placeholder(fill.copy(alpha = fill.alpha * alpha), RoundedCornerShape(dimensions.radiusLg), pulse),
            )
        }
    }
}

/** A note along the bottom that a show can't be opened. It goes after a few seconds. */
@Composable
private fun Toast(
    cantOpen: ScheduleEvent.CantOpen,
    onShown: () -> Unit,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    LaunchedEffect(cantOpen) {
        delay(TOAST_MILLIS)
        onShown()
    }
    Text(
        stringResource(if (cantOpen.tryAgain) R.string.schedule_cant_open_retry else R.string.schedule_cant_open),
        style = NeoTheme.typography.label.copy(fontWeight = FontWeight.SemiBold),
        color = colors.focusText,
        modifier =
            modifier
                .padding(bottom = ToastBottom)
                .shadow(24.dp, CircleShape)
                .background(colors.textPrimary, CircleShape)
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

private fun Instant.time(context: android.content.Context): String = DateFormat.getTimeFormat(context).format(Date(toEpochMilliseconds()))

private fun Instant.format(pattern: String): String = SimpleDateFormat(pattern, Locale.getDefault()).format(Date(toEpochMilliseconds()))

private fun AirDate.format(pattern: String): String =
    SimpleDateFormat(pattern, Locale.getDefault()).format(
        Calendar.getInstance().apply { set(year, month - 1, day, 12, 0, 0) }.time,
    )
