package ani.saikou.neo.tv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.extension.api.Quality
import ani.saikou.neo.extension.api.Server
import ani.saikou.neo.extension.api.Stream
import ani.saikou.neo.shared.playback.ControlsViewModel
import ani.saikou.neo.shared.playback.FoundStream
import ani.saikou.neo.shared.playback.PLAYBACK_SPEEDS
import ani.saikou.neo.shared.playback.PanelTab
import ani.saikou.neo.shared.playback.PlayServer
import ani.saikou.neo.shared.playback.PlayerState
import ani.saikou.neo.shared.playback.formatSpeed
import ani.saikou.neo.shared.playback.formatSubtitleDelay
import ani.saikou.neo.shared.playback.nextSubtitleDelay
import ani.saikou.neo.shared.playback.shownServerName
import ani.saikou.neo.shared.settings.AudioDefault
import ani.saikou.neo.shared.settings.LookRow
import ani.saikou.neo.shared.settings.SubtitleLanguage
import ani.saikou.neo.shared.settings.lookRow
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.details.editionName
import ani.saikou.neo.tv.details.serverTag
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.theme.WindowScrolling
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoOptionRow
import ani.saikou.neo.tv.ui.NeoPanel
import ani.saikou.neo.tv.ui.NeoRow
import ani.saikou.neo.tv.ui.PanelDivider
import ani.saikou.neo.tv.ui.PanelHeading
import ani.saikou.neo.tv.ui.keepsArrowsIn

internal const val PLAYER_PANEL_TAG = "player-panel"
internal const val PLAYER_PANEL_TIMING_TAG = "player-panel-timing"

internal fun playerPanelHalfTag(half: PanelHalf) = "player-panel-$half"

/** A half of a panel that has two lists. */
internal enum class PanelHalf {
    Audio,
    Subtitles,
    Quality,
    Server,
}

// From the design's Components page.
private val HalvesHeight = 44.dp
private val HalvesPadding = 4.dp
private val SpeedHeight = 49.dp
private val HeadingPaddingX = 14.dp
private val HeadingPaddingY = 5.dp
private val RowGap = 6.dp
private val OptionHeight = 42.dp
private val GreyPaddingY = 11.dp
private val StepGap = 6.dp
private val StepIcon = 20.dp
private val StepArrow = 16.dp
private val ListHeadingHeight = 30.dp
private val FadeHeight = 36.dp
private val BarWidth = 3.dp
private val BarOut = 11.dp
private val BarMin = 36.dp
private const val PANEL_SCRIM = 0.5f
private const val GREYED = 0.5f

// Up to this many choices show as one list, under a heading each. More than that, each list has the panel to itself.
private const val CHOICES_TOGETHER = 5

// The qualities and servers have no rows under them, so one more fits.
private const val SERVERS_TOGETHER = 6

/** One choice in a list: picking it takes effect at once, and the panel stays open. */
private class Choice(
    val key: String,
    val name: String,
    val picked: Boolean,
    val help: String? = null,
    // In the language set in Settings, so it's listed first.
    val yours: Boolean = false,
    val pick: () -> Unit,
)

private const val SUBTITLES_OFF = "subtitles-off"

/** Choices under a [title], such as a source's servers. */
private class ChoiceGroup(
    val title: String?,
    val choices: List<Choice>,
)

/**
 * The side panel, over the video as it keeps playing: audio and subtitles, quality and server, or speed. Focus starts on
 * what's picked. Short lists sit together; long ones take turns, with the two names over them to switch by, which Left
 * and Right do from the rows too. The subtitle [looks] open over the tracks while [looksOpen], and Back, which the
 * controls handle, goes from them to their row.
 */
@Composable
internal fun BoxScope.PlayerPanel(
    tab: PanelTab,
    state: PlayerState<Stream>,
    answered: FoundStream<Stream>,
    actions: PlayerActions,
    playback: Playback,
    controls: ControlsViewModel,
    looks: Looks,
    looksOpen: Boolean,
) {
    // Without the scrim while the looks are open, so subtitles show in their true colours.
    if (!looksOpen) Box(Modifier.matchParentSize().background(NeoTheme.colors.bgPlayer.copy(alpha = PANEL_SCRIM)))
    NeoPanel(Modifier.keepsArrowsIn().testTag(PLAYER_PANEL_TAG)) {
        // Whether the looks were open last time, so leaving them puts focus back on their row.
        var looksWere by remember { mutableStateOf(looksOpen) }
        val lookRow = remember { FocusRequester() }
        LaunchedEffect(looksOpen) {
            if (looksWere && !looksOpen) {
                withFrameNanos {}
                lookRow.requestFocus()
            }
            looksWere = looksOpen
        }
        when {
            looksOpen -> LookPage(looks)
            tab == PanelTab.Tracks -> Tracks(state, answered, actions, playback, looks, controls::openLooks, lookRow, fromLooks = looksWere)
            tab == PanelTab.Speed -> Speeds(playback)
            else -> QualityAndServer(tab, state, answered, actions, playback, controls::openPanel)
        }
    }
}

/** The audio and subtitles to pick from, then how the subtitles look and when they show. Focus starts on the picked subtitle. */
@Composable
private fun ColumnScope.Tracks(
    state: PlayerState<Stream>,
    answered: FoundStream<Stream>,
    actions: PlayerActions,
    playback: Playback,
    looks: Looks,
    openLooks: () -> Unit,
    lookRow: FocusRequester,
    fromLooks: Boolean,
) {
    // Audio served apart from the video is the source's to list. The player only knows the one playing.
    val apart =
        answered.audio.mapIndexed { index, name ->
            Choice("audio-$index", name, index == state.pickedAudio, yours = looks.audioLanguage.pick(listOf(name)) != null) {
                actions.onAudio(index, playback.positionMs)
            }
        }
    val audio = apart.ifEmpty { playback.audioChoices(looks.audioLanguage) }
    val subtitles = playback.subtitleChoices(looks.subtitleLanguage)
    var half by rememberSaveable { mutableStateOf(PanelHalf.Subtitles) }
    // Back from the looks, focus goes to their row. A list turned to after that takes focus as usual.
    var turned by remember { mutableStateOf(false) }
    val turn = { to: PanelHalf ->
        turned = true
        half = to
    }
    PanelHeading(stringResource(R.string.player_audio_subtitles), stringResource(R.string.player_panel_tracks_about))
    val audioTitle = stringResource(R.string.player_panel_audio)
    val subtitlesTitle = stringResource(R.string.player_panel_subtitles)
    when {
        // With no audio track to pick, an empty Audio list only adds noise.
        audio.isEmpty() -> {
            Choices(listOf(ChoiceGroup(subtitlesTitle, subtitles)), subtitles, focuses = !fromLooks)
        }

        audio.size + subtitles.size <= CHOICES_TOGETHER -> {
            Choices(
                listOf(ChoiceGroup(audioTitle, audio), ChoiceGroup(subtitlesTitle, subtitles)),
                subtitles,
                focuses = !fromLooks,
            )
        }

        else -> {
            val shown = if (half == PanelHalf.Audio) audio else subtitles
            Halves(
                listOf(
                    PanelHalf.Audio to stringResource(R.string.player_panel_count, audioTitle, audio.size),
                    PanelHalf.Subtitles to stringResource(R.string.player_panel_count, subtitlesTitle, subtitles.size),
                ),
                half,
                turn,
            ) { focuses ->
                key(half) {
                    Choices(
                        byLanguage(shown),
                        shown,
                        focuses = if (turned) focuses else !fromLooks,
                        modifier = Modifier.turns(half, turn),
                    )
                }
            }
        }
    }
    PanelDivider()
    val row = lookRow(playback.subtitles.any { it.selected }, state.server.server.edition)
    val lookTitle = stringResource(R.string.player_look)
    when (row) {
        LookRow.READY -> {
            NeoOptionRow(
                name = lookTitle,
                onClick = openLooks,
                icon = NeoIcons.Subtitles,
                value = lookName(looks.subtitles.pick.look),
                modifier = Modifier.focusRequester(lookRow).testTag(PLAYER_PANEL_LOOK_TAG),
            )
        }

        LookRow.OFF -> {
            GreyRow(lookTitle, stringResource(R.string.player_look_off), Modifier.testTag(PLAYER_PANEL_LOOK_TAG))
        }

        LookRow.BURNED -> {
            GreyRow(lookTitle, stringResource(R.string.player_look_burned), Modifier.testTag(PLAYER_PANEL_LOOK_TAG))
        }
    }
    // With no subtitles on, there's nothing to move. Ones in the picture can't be.
    if (row == LookRow.READY) {
        StepRow(
            name = stringResource(R.string.player_panel_timing),
            value = formatSubtitleDelay(playback.subtitleDelayMs),
            icon = NeoIcons.Waiting,
            onStep = { later -> playback.changeSubtitleDelay(nextSubtitleDelay(playback.subtitleDelayMs, later)) },
            onClick = { playback.changeSubtitleDelay(0) },
            modifier = Modifier.testTag(PLAYER_PANEL_TIMING_TAG),
        )
    }
}

@Composable
private fun Playback.audioChoices(language: AudioDefault): List<Choice> {
    val tracks = audio
    return tracks.mapIndexed { index, track ->
        // A stream's only audio is its own, so it says that rather than a number (#720).
        val unnamed =
            if (tracks.size == 1) {
                stringResource(R.string.player_panel_original_audio)
            } else {
                stringResource(R.string.player_panel_audio_track, index + 1)
            }
        Choice(
            "audio-$index",
            track.label ?: unnamed,
            track.selected,
            yours =
                language.pick(listOfNotNull(track.label, track.language)) != null,
        ) {
            selectTrack(track)
        }
    }
}

@Composable
private fun Playback.subtitleChoices(language: SubtitleLanguage): List<Choice> {
    val tracks = subtitles
    val off = Choice(SUBTITLES_OFF, stringResource(R.string.player_panel_off), tracks.none { it.selected }, pick = ::subtitlesOff)
    return listOf(off) +
        tracks.mapIndexed { index, track ->
            Choice(
                "subtitles-$index",
                track.label ?: stringResource(R.string.player_panel_track, index + 1),
                track.selected,
                yours = language.matches(track.language, track.label.orEmpty()),
            ) { selectTrack(track) }
        }
}

/** A long list of tracks: the language set in Settings first, with Off under it, then the rest. With none in it, as the stream has them. */
@Composable
private fun byLanguage(choices: List<Choice>): List<ChoiceGroup> {
    val (yours, others) = choices.partition { it.yours }
    if (yours.isEmpty()) return listOf(ChoiceGroup(null, choices))
    val (off, rest) = others.partition { it.key == SUBTITLES_OFF }
    return listOf(
        ChoiceGroup(stringResource(R.string.player_panel_your_languages), yours + off),
        ChoiceGroup(stringResource(R.string.player_panel_all_languages), rest),
    ).filter { it.choices.isNotEmpty() }
}

/** The heights the stream has, then every server listed for the episode under its source. Focus starts on what plays. */
@Composable
private fun ColumnScope.QualityAndServer(
    tab: PanelTab,
    state: PlayerState<Stream>,
    answered: FoundStream<Stream>,
    actions: PlayerActions,
    playback: Playback,
    onTab: (PanelTab) -> Unit,
) {
    val height = state.height(answered)
    val heights =
        answered.heights.map { each ->
            Choice(
                "quality-$each",
                stringResource(R.string.player_quality, each),
                each == height,
            ) { actions.onQuality(each, playback.positionMs) }
        }
    // Every server listed, not just those the request held, so the one playing is there to tick (#760).
    val bySource = state.servers.groupBy { it.source }
    val together = heights.size + state.servers.size <= SERVERS_TOGETHER
    val servers =
        bySource.map { (source, servers) ->
            val title = if (together && bySource.size == 1) stringResource(R.string.player_panel_server) else source.name
            ChoiceGroup(
                title,
                servers.map { each ->
                    Choice(
                        serverTag(source.id, each.server.id),
                        shownServerName(each.server.name, source.name) ?: stringResource(R.string.server_default),
                        each == state.server,
                        serverFacts(each, failed = each in state.failed),
                    ) { actions.onServer(each, playback.positionMs) }
                },
            )
        }
    val quality = stringResource(R.string.player_panel_quality)
    PanelHeading(
        if (together) quality else stringResource(R.string.player_panel_quality_server),
        stringResource(R.string.player_panel_quality_about),
    )
    val half = if (tab == PanelTab.Server) PanelHalf.Server else PanelHalf.Quality
    if (together) {
        Choices(listOf(ChoiceGroup(null, heights)) + servers, if (half == PanelHalf.Server) servers.flatMap { it.choices } else heights)
        return
    }

    fun turn(to: PanelHalf) = onTab(if (to == PanelHalf.Server) PanelTab.Server else PanelTab.Quality)
    Halves(
        listOf(
            PanelHalf.Quality to stringResource(R.string.player_panel_count_text, quality, stringResource(R.string.player_quality, height)),
            PanelHalf.Server to
                stringResource(R.string.player_panel_count, stringResource(R.string.player_panel_server), state.servers.size),
        ),
        half,
        ::turn,
    ) { focuses ->
        key(half) {
            val shown = if (half == PanelHalf.Server) servers else listOf(ChoiceGroup(null, heights))
            Choices(shown, shown.flatMap { it.choices }, focuses = focuses, modifier = Modifier.turns(half, ::turn))
        }
    }
}

/** Such as "1080p · Sub": a server's best quality and its edition. One that [failed] in the player says so first. */
@Composable
private fun serverFacts(
    server: PlayServer,
    failed: Boolean,
) = listOfNotNull(
    if (failed) stringResource(R.string.streams_failed) else null,
    server.server.qualities
        .firstOrNull()
        ?.let { stringResource(R.string.player_quality, it) },
    editionName(server.server.edition),
).joinToString(" · ")

@Composable
private fun ColumnScope.Speeds(playback: Playback) {
    PanelHeading(stringResource(R.string.player_panel_speed), stringResource(R.string.player_panel_speed_about))
    val speeds =
        PLAYBACK_SPEEDS.map { speed ->
            val name =
                if (speed ==
                    1f
                ) {
                    stringResource(R.string.player_speed_normal)
                } else {
                    stringResource(R.string.player_speed, formatSpeed(speed))
                }
            Choice("speed-$speed", name, speed == playback.speed) { playback.changeSpeed(speed) }
        }
    Choices(listOf(ChoiceGroup(null, speeds)), speeds, minHeight = SpeedHeight)
}

/**
 * The names of a panel's two lists, over the one that's [shown]. Focus on a name shows its list. [content] is told
 * whether its list should take focus as it shows, which it shouldn't while focus is up here.
 */
@Composable
private fun ColumnScope.Halves(
    halves: List<Pair<PanelHalf, String>>,
    shown: PanelHalf,
    onShow: (PanelHalf) -> Unit,
    content: @Composable ColumnScope.(focuses: Boolean) -> Unit,
) {
    val colors = NeoTheme.colors
    var inHalves by remember { mutableStateOf(false) }
    val focus = remember { halves.associate { (half, _) -> half to FocusRequester() } }
    Row(
        Modifier
            .fillMaxWidth()
            .height(HalvesHeight)
            .background(colors.glassLow, CircleShape)
            .padding(HalvesPadding)
            .onFocusChanged { inHalves = it.hasFocus }
            // Up from the list lands on the name of the list it came from.
            .focusProperties { onEnter = { if (requestedFocusDirection == FocusDirection.Up) focus.getValue(shown).requestFocus() } }
            .focusGroup(),
    ) {
        for ((half, name) in halves) {
            NeoRow(
                onClick = { onShow(half) },
                corner = HalvesHeight / 2,
                fill = if (half == shown) colors.glassHigh else Color.Transparent,
                modifier =
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .focusRequester(focus.getValue(half))
                        .onFocusChanged { if (it.isFocused && half != shown) onShow(half) }
                        .semantics { selected = half == shown }
                        .testTag(playerPanelHalfTag(half)),
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(name, style = NeoTheme.typography.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
    content(!inHalves)
}

/** Left shows the first list and Right the second, leaving the other keys to focus. */
private fun Modifier.turns(
    shown: PanelHalf,
    onShow: (PanelHalf) -> Unit,
) = onKeyEvent { event ->
    val to =
        when (event.key) {
            Key.DirectionLeft -> if (shown == PanelHalf.Subtitles) PanelHalf.Audio else PanelHalf.Quality
            Key.DirectionRight -> if (shown == PanelHalf.Audio) PanelHalf.Subtitles else PanelHalf.Server
            else -> return@onKeyEvent false
        }
    val sameKind = (to == PanelHalf.Audio || to == PanelHalf.Subtitles) == (shown == PanelHalf.Audio || shown == PanelHalf.Subtitles)
    if (sameKind && to != shown && event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) onShow(to)
    true
}

/**
 * [groups] of choices in a list that scrolls with focus, with a bar beside it and a fade under it while there's more.
 * It opens with the picked one of [starts] in sight, which takes focus when it [focuses].
 */
@Composable
private fun ColumnScope.Choices(
    groups: List<ChoiceGroup>,
    starts: List<Choice>,
    modifier: Modifier = Modifier,
    focuses: Boolean = true,
    minHeight: Dp = OptionHeight,
) {
    val first = (starts.firstOrNull { it.picked } ?: starts.firstOrNull())?.key
    val start = remember { FocusRequester() }
    // A row or two over it shows that there's more above.
    PanelList(modifier, rememberLazyListState((groups.indexOfKey(first) - 2).coerceAtLeast(0))) {
        for ((index, group) in groups.withIndex()) {
            group.title?.let { title ->
                item(key = "title-$index") {
                    if (index > 0 && groups[index - 1].title == null) PanelDivider()
                    ListHeading(title)
                }
            }
            items(group.choices, key = { it.key }) { choice ->
                NeoOptionRow(
                    name = choice.name,
                    help = choice.help,
                    ticked = choice.picked,
                    onClick = choice.pick,
                    minHeight = minHeight,
                    modifier = if (choice.key == first) Modifier.focusRequester(start) else Modifier,
                )
            }
        }
    }
    LaunchedEffect(Unit) {
        if (!focuses) return@LaunchedEffect
        // The list lays its rows out a frame after it's composed.
        withFrameNanos {}
        start.requestFocus()
    }
}

/** How far down the list the choice with [key] is, counting the titles. */
private fun List<ChoiceGroup>.indexOfKey(key: String?): Int {
    var at = 0
    for (group in this) {
        if (group.title != null) at++
        val found = group.choices.indexOfFirst { it.key == key }
        if (found >= 0) return at + found
        at += group.choices.size
    }
    return 0
}

/** A panel's rows, as tall as they need up to what the panel has left. What's past the foot fades out, and a bar says how far down it is. */
@Composable
internal fun ColumnScope.PanelList(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val bar = NeoTheme.colors.lineStrong
    WindowScrolling(leading = ListHeadingHeight, trailing = FadeHeight) {
        LazyColumn(
            state = state,
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .drawWithContent {
                        drawContent()
                        scrollBar(state, bar)
                    }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        if (state.canScrollForward) {
                            drawRect(
                                Brush.verticalGradient(1f - FadeHeight.toPx() / size.height to Color.Black, 1f to Color.Transparent),
                                blendMode = BlendMode.DstIn,
                            )
                        }
                    }.then(modifier),
            verticalArrangement = Arrangement.spacedBy(RowGap),
            content = content,
        )
    }
}

// The list's place in all its rows, a little outside them. Rows are close enough in height for the count to do.
private fun DrawScope.scrollBar(
    state: LazyListState,
    color: Color,
) {
    if (!state.canScrollForward && !state.canScrollBackward) return
    val info = state.layoutInfo
    val seen = info.visibleItemsInfo
    val first = seen.firstOrNull() ?: return
    val total = info.totalItemsCount.toFloat()
    val length = (size.height * seen.size / total).coerceIn(BarMin.toPx(), size.height)
    val hidden = (total - seen.size).coerceAtLeast(1f)
    val at =
        when {
            !state.canScrollForward -> 1f
            else -> ((first.index - first.offset.toFloat() / first.size.coerceAtLeast(1)) / hidden).coerceIn(0f, 1f)
        }
    drawRoundRect(
        color,
        topLeft = Offset(size.width + BarOut.toPx() - BarWidth.toPx(), (size.height - length) * at),
        size = Size(BarWidth.toPx(), length),
        cornerRadius = CornerRadius(BarWidth.toPx() / 2),
    )
}

@Composable
internal fun ListHeading(text: String) =
    Text(
        text,
        style = NeoTheme.typography.captionStrong,
        color = NeoTheme.colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = HeadingPaddingX, vertical = HeadingPaddingY),
    )

/** A row that can't be used now, with [why]. Focus passes over it. */
@Composable
internal fun GreyRow(
    name: String,
    why: String?,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    Column(
        modifier
            .fillMaxWidth()
            .alpha(GREYED)
            .semantics(mergeDescendants = true) { disabled() }
            .background(colors.row, RoundedCornerShape(NeoTheme.dimensions.radiusCard))
            .heightIn(min = OptionHeight)
            .padding(horizontal = HeadingPaddingX, vertical = GreyPaddingY),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(name, style = NeoTheme.typography.label, color = colors.textPrimary)
        why?.let { Text(it, style = NeoTheme.typography.caption, color = colors.textSecondary) }
    }
}

/** A row whose [value] Left and Right change, held to go on changing it. [onClick] is for OK. */
@Composable
internal fun StepRow(
    name: String,
    value: String,
    onStep: (forward: Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) = NeoRow(
    onClick,
    modifier
        .onKeyEvent { event ->
            if (event.key != Key.DirectionLeft && event.key != Key.DirectionRight) return@onKeyEvent false
            if (event.type == KeyEventType.KeyDown) onStep(event.key == Key.DirectionRight)
            true
        }.semantics { stateDescription = value },
) { focused ->
    val style = NeoTheme.typography.label
    Row(
        Modifier.heightIn(min = OptionHeight).padding(horizontal = HeadingPaddingX),
        horizontalArrangement = Arrangement.spacedBy(StepGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, contentDescription = null, modifier = Modifier.padding(end = StepGap).size(StepIcon)) }
        Text(name, style = style, modifier = Modifier.weight(1f))
        // The arrows say which keys change it, so they show only when those keys would.
        if (focused) Icon(NeoIcons.ChevronLeft, contentDescription = null, modifier = Modifier.size(StepArrow))
        Text(
            value,
            style = style.copy(fontFeatureSettings = "tnum"),
            color = if (focused) Color.Unspecified else NeoTheme.colors.textSecondary,
        )
        if (focused) Icon(NeoIcons.Chevron, contentDescription = null, modifier = Modifier.size(StepArrow))
    }
}
