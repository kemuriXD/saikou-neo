package ani.saikou.neo.tv.player

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.Text
import ani.saikou.neo.extension.api.Stream
import ani.saikou.neo.shared.playback.ControlsViewModel
import ani.saikou.neo.shared.playback.FoundStream
import ani.saikou.neo.shared.playback.PanelTab
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.shared.playback.PlayerState
import ani.saikou.neo.shared.playback.SegmentKind
import ani.saikou.neo.shared.playback.Stretch
import ani.saikou.neo.shared.playback.UpNextEpisode
import ani.saikou.neo.shared.playback.at
import ani.saikou.neo.shared.playback.endsAtMs
import ani.saikou.neo.shared.playback.formatJump
import ani.saikou.neo.shared.playback.formatPlaybackTime
import ani.saikou.neo.shared.playback.formatSpeed
import ani.saikou.neo.shared.playback.shownServerName
import ani.saikou.neo.shared.playback.stretches
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.details.editionName
import ani.saikou.neo.tv.home.displayTitle
import ani.saikou.neo.tv.home.parseColour
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoIconButton
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoSurface
import java.util.Date
import kotlin.math.abs

internal const val PLAYER_CONTROLS_TAG = "player-controls"
internal const val PLAYER_BAR_TAG = "player-bar"
internal const val PLAYER_PLAY_PAUSE_TAG = "player-play-pause"
internal const val PLAYER_SCRUB_TAG = "player-scrub"
internal const val PLAYER_NUDGE_TAG = "player-nudge"
internal const val PLAYER_NEXT_TAG = "player-next"

// From the design.
private val SideMargin = 48.dp
private val EdgeMargin = 27.dp
private val BarAboveButtons = 96.dp
private val BarAlone = 64.dp
private val BarFocused = 8.dp
private val BarResting = 5.dp
private val BarGap = 3.dp
private val BarRadius = 3.dp
private val BarRow = 24.dp
private val Head = 18.dp
private val HeadRing = 26.dp
private val FromMark = 20.dp
private val ButtonsHeight = 52.dp
private val NextThumbWidth = 78.dp
private val NextThumbHeight = 44.dp
private val NextTitleWidth = 220.dp
private const val NEXT_LABEL_ALPHA = 0.72f
private val ScrubAbove = 132.dp
private val ScrubWidth = 240.dp
private val PillHeight = 44.dp
private val PillPadding = 18.dp
private val PartColor = Color(0xFF9FB4FF)
private const val PART_FILL_ALPHA = 0.45f
private const val PART_LABEL_ALPHA = 0.95f
private const val PLAIN_FILL_ALPHA = 0.25f
private const val HEAD_RING_ALPHA = 0.25f
private const val FROM_MARK_ALPHA = 0.6f
private const val HINT_ALPHA = 0.85f
private const val DIMMED_ALPHA = 0.38f

// How often the time on screen is read from the player while it shows.
private const val TICK_MS = 250L

private val VideoKeys = setOf(Key.MediaFastForward, Key.MediaRewind, Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause)

/**
 * The remote's controls over the playing video. Hidden, OK or Down shows them without pausing, and Left or Right
 * seek 10 s with a slim line. Shown, they sit on the bar. Holding Left or Right picks a spot to jump to: OK jumps there
 * and Back stays. Back hides them. Menu, or a button for it, opens the side panel over the video. Up, from the video
 * or the bar, or the Episodes button, opens the episodes drawer.
 */
@Composable
internal fun BoxScope.PlayerControls(
    state: PlayerState<Stream>,
    answered: FoundStream<Stream>,
    request: PlayRequest,
    actions: PlayerActions,
    playback: Playback,
    controls: ControlsViewModel,
    looks: Looks = Looks(),
    onSubtitlesAbove: (windowY: Float?) -> Unit = {},
) {
    val shown by controls.state.collectAsStateWithLifecycle()
    // The episode's details after a long pause, though not under "Update AniList as you watch?" (ADR 0079).
    val resting = shown.resting && state.askAniList == null
    val visible = shown.shown || shown.nudgeMs != null || resting
    var positionMs by remember { mutableLongStateOf(playback.positionMs) }
    var durationMs by remember { mutableLongStateOf(playback.durationMs) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    fun read() {
        positionMs = playback.positionMs
        durationMs = playback.durationMs
        nowMs = System.currentTimeMillis()
    }
    LaunchedEffect(visible) {
        read()
        var last = 0L
        // Every frame, but the time is only read a few times a second.
        while (visible) {
            withInfiniteAnimationFrameMillis {
                if (it - last >= TICK_MS) {
                    last = it
                    read()
                }
            }
        }
    }

    // The question pauses the video, but nobody has left it paused.
    LaunchedEffect(playback.playing, state.askAniList == null) {
        controls.playingChanged(playback.playing || state.askAniList != null)
    }
    // The key that carried on from the episode's details, so its release does nothing either.
    var wokeBy by remember { mutableStateOf<Key?>(null) }

    fun carryOn() {
        controls.wake()
        playback.play()
    }

    val root = remember { FocusRequester() }
    val bar = remember { FocusRequester() }
    val playPause = remember { FocusRequester() }
    var onBar by remember { mutableStateOf(false) }
    val hold = remember { HeldKey() }
    var backDown by remember { mutableStateOf(false) }
    // A Back press the controls acted on, which the Back handler may still be given too.
    var backTaken by remember { mutableStateOf(false) }
    val pills = remember { PanelTab.entries.associateWith { FocusRequester() } }
    val episodesPill = remember { FocusRequester() }
    var panelFrom by remember { mutableStateOf<PanelTab?>(null) }
    var drawerFromPill by remember { mutableStateOf(false) }
    val episodes = request.episodes?.takeIf { it.canSwitch }
    val covered = shown.panel != null || shown.episodes
    // The panel and the drawer take focus themselves, and give it back to the button that opened them.
    LaunchedEffect(shown.shown, covered) {
        if (covered) return@LaunchedEffect
        val from = panelFrom?.let(pills::getValue) ?: episodesPill.takeIf { drawerFromPill } ?: bar
        if (shown.shown) from.requestFocus() else root.requestFocus()
        panelFrom = null
        drawerFromPill = false
    }
    // One left open would come back over the next stream.
    DisposableEffect(controls) {
        onDispose {
            if (controls.state.value.panel != null) controls.closePanel(playing = false)
            if (controls.state.value.episodes) controls.closeEpisodes(playing = false)
        }
    }

    fun openPanel(tab: PanelTab) {
        panelFrom = tab
        controls.openPanel(tab)
    }

    fun openEpisodes() {
        drawerFromPill = true
        controls.openEpisodes()
    }

    fun toggle() {
        if (playback.playing) playback.pause() else playback.play()
        controls.show(playback.playing)
    }

    fun seek(forward: Boolean) {
        val to = playback.positionMs + controls.nudge(forward)
        playback.seekTo(to.coerceIn(0, playback.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE))
        read()
    }

    fun back() {
        when {
            shown.looks -> controls.closeLooks()
            shown.panel != null -> controls.closePanel(playback.playing)
            shown.episodes -> controls.closeEpisodes(playback.playing)
            shown.scrub != null -> controls.stay()
            else -> controls.hide()
        }
    }

    fun onKey(event: KeyEvent): Boolean {
        // A new press: the last one the controls took has had its turn at the Back handler.
        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) backTaken = false
        if (resting) {
            if (event.type == KeyEventType.KeyDown) {
                wokeBy = event.key
                carryOn()
            }
            return true
        }
        if (event.type == KeyEventType.KeyUp && wokeBy == event.key) {
            wokeBy = null
            return true
        }
        // Compose turns an unclaimed Back into a focus move out to the nearest focusable parent, this box. From the bar,
        // a button, or a row of the panel, that took the first Back before the Back handler saw it (#498, #720), so the
        // controls take it here. From Android 13 the same press can reach the Back handler as well, which then skips it.
        if (event.key == Key.Back || event.key == Key.Escape) {
            if (event.type == KeyEventType.KeyDown && ((shown.shown && !covered) || shown.panel != null)) {
                if (event.nativeKeyEvent.repeatCount == 0) {
                    backTaken = true
                    back()
                }
                backDown = true
                return true
            }
            // The release of a Back taken here, so nothing after sees half a press.
            if (event.type == KeyEventType.KeyUp && backDown) {
                backDown = false
                return true
            }
            return false
        }
        val scrubbing = shown.scrub != null
        val native = event.nativeKeyEvent
        val forward = event.key == Key.DirectionRight || event.key == Key.MediaFastForward
        // The panel's and the drawer's rows take the arrows and OK. The remote's play and seek keys still work the video.
        if (covered && event.key !in VideoKeys && event.key != Key.Menu) return false
        return when (event.key) {
            Key.Menu -> {
                if (event.type == KeyEventType.KeyDown && native.repeatCount == 0 && !scrubbing) {
                    if (shown.panel == null) controls.openPanel(PanelTab.Tracks) else controls.closePanel(playback.playing)
                }
                true
            }

            Key.DirectionLeft, Key.DirectionRight -> {
                // On the buttons, Left and Right move between them.
                if (shown.shown && !onBar && !scrubbing) return false
                if (event.type == KeyEventType.KeyDown) {
                    if (native.repeatCount == 0) {
                        hold.press(event.key)
                    } else {
                        hold.held = true
                        controls.scrub(forward, held = true, playback.positionMs, playback.durationMs)
                    }
                } else if (event.type == KeyEventType.KeyUp && hold.pressed == event.key) {
                    when {
                        hold.held -> controls.released()
                        scrubbing -> controls.scrub(forward, held = false, playback.positionMs, playback.durationMs)
                        else -> seek(forward)
                    }
                    hold.press(null)
                }
                true
            }

            Key.MediaFastForward, Key.MediaRewind -> {
                if (event.type == KeyEventType.KeyDown) seek(forward)
                true
            }

            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (shown.shown && !onBar && !scrubbing) return false
                if (event.type == KeyEventType.KeyDown && native.repeatCount == 0) {
                    val target = controls.jump()
                    // Hidden, with Skip opening or Skip ending up, OK presses it.
                    val skipTo = if (!shown.shown && state.skip != null) actions.onSkip() else null
                    when {
                        skipTo != null -> {
                            playback.seekTo(skipTo)
                            read()
                        }

                        target != null -> {
                            playback.seekTo(target)
                            read()
                        }

                        // Hidden, OK only shows them, so you can see where you are before choosing (#500).
                        !shown.shown -> {
                            controls.show(playback.playing)
                        }

                        else -> {
                            toggle()
                        }
                    }
                }
                true
            }

            Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
                if (event.type == KeyEventType.KeyDown) toggle()
                true
            }

            Key.DirectionDown -> {
                if (!shown.shown && event.type == KeyEventType.KeyDown) controls.show(playback.playing)
                // From the bar, Down moves to the buttons.
                !(shown.shown && onBar && !scrubbing)
            }

            // From the buttons, Up goes back to the bar. Elsewhere it opens the episodes drawer.
            Key.DirectionUp -> {
                val toBar = shown.shown && !onBar && !scrubbing
                if (!toBar && !scrubbing && episodes != null && event.type == KeyEventType.KeyDown && native.repeatCount == 0) {
                    controls.openEpisodes()
                }
                !toBar
            }

            else -> {
                false
            }
        }
    }

    // Kept on for a press the controls took, so it can't fall through to leaving the player once they've gone.
    BackHandler(enabled = shown.shown || covered || backTaken) {
        if (backTaken) backTaken = false else back()
    }
    BackHandler(enabled = resting, onBack = ::carryOn)

    Box(
        Modifier
            .matchParentSize()
            .focusRequester(root)
            .focusable()
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && shown.shown) controls.touched(playback.playing)
                false
            }.onKeyEvent(::onKey),
    ) {
        val bars = remember(state.segments, durationMs) { stretches(state.segments, durationMs) }
        val scrub = shown.scrub
        // The highest of the bar, the time and the scrub time, for subtitles to stay above (#358).
        var barTop by remember { mutableStateOf<Float?>(null) }
        var scrubTop by remember { mutableStateOf<Float?>(null) }
        val bottomShown = shown.panel == null && !(shown.episodes && episodes != null) && (shown.shown || shown.nudgeMs != null)
        val above = if (bottomShown) listOfNotNull(barTop, scrubTop.takeIf { scrub != null }).minOrNull() else null
        LaunchedEffect(above) { onSubtitlesAbove(above) }
        val headMs = scrub?.targetMs ?: positionMs
        val panel = shown.panel
        when {
            resting -> {
                PausedAWhile(request, positionMs, durationMs, nowMs, playback.speed)
            }

            panel != null -> {
                PlayerPanel(panel, state, answered, actions, playback, controls, looks, shown.looks)
            }

            shown.episodes && episodes != null -> {
                PlayerEpisodes(
                    request,
                    episodes,
                    playback,
                    onPick = actions.onEpisode,
                    onClose = { controls.closeEpisodes(playback.playing) },
                )
            }

            shown.shown -> {
                Box(Modifier.matchParentSize().background(controlsScrim(scrub != null)).testTag(PLAYER_CONTROLS_TAG))
                TopStrip(state, answered, request, nowMs, Modifier.align(Alignment.TopStart))
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = SideMargin, end = SideMargin, bottom = if (scrub == null) BarAboveButtons else BarAlone)
                        .onGloballyPositioned { barTop = it.positionInWindow().y },
                ) {
                    SegmentBar(
                        bars,
                        positionMs,
                        headMs,
                        durationMs,
                        fromMs = scrub?.fromMs,
                        focused = onBar || scrub != null,
                        modifier =
                            Modifier
                                .focusRequester(bar)
                                .focusProperties { down = playPause }
                                .onFocusChanged { onBar = it.isFocused }
                                .focusable()
                                .testTag(PLAYER_BAR_TAG),
                    )
                    TimeLine(bars, headMs, durationMs, nowMs, playback.speed, state.segments.isNotEmpty())
                }
                if (scrub == null) {
                    Buttons(
                        state.height(answered),
                        request,
                        state.next,
                        actions.onNext,
                        playback,
                        controls,
                        playPause,
                        pills,
                        ::openPanel,
                        // With no other episode to go to, there's nothing for it to open.
                        (::openEpisodes).takeIf { episodes != null },
                        episodesPill,
                        Modifier.align(Alignment.BottomStart),
                    )
                } else {
                    ScrubReadout(scrub.targetMs, scrub.jumpMs, durationMs) { scrubTop = it }
                    ScrubHints(scrub.fromMs, Modifier.align(Alignment.BottomCenter))
                }
            }

            shown.nudgeMs != null -> {
                state.skip?.let { SkipButton(it) }
                Nudge(
                    shown.nudgeMs ?: 0,
                    bars,
                    positionMs,
                    durationMs,
                    Modifier.align(Alignment.BottomStart).onGloballyPositioned { barTop = it.positionInWindow().y },
                )
            }

            else -> {
                state.skip?.let { SkipButton(it) }
            }
        }
    }
}

/** Which of Left or Right is down, and whether it has been held long enough to repeat. */
private class HeldKey {
    var pressed: Key? = null
        private set
    var held = false

    fun press(key: Key?) {
        pressed = key
        held = false
    }
}

@Composable
private fun controlsScrim(scrubbing: Boolean): Brush {
    val scrim = NeoTheme.colors.scrimPlayer
    val top = if (scrubbing) 0.7f else 0.85f
    val middle = if (scrubbing) 0.2f else 0f
    return Brush.verticalGradient(
        0f to scrim.copy(alpha = top),
        0.25f to scrim.copy(alpha = 0f),
        0.5f to scrim.copy(alpha = middle),
        1f to scrim.copy(alpha = 0.92f),
    )
}

/** The show and episode on the left; the clock and what's playing on the right. */
@Composable
private fun TopStrip(
    state: PlayerState<Stream>,
    answered: FoundStream<Stream>,
    request: PlayRequest,
    nowMs: Long,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val context = LocalContext.current
    Row(
        modifier.fillMaxWidth().padding(start = SideMargin, end = SideMargin, top = EdgeMargin),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                request.show.card
                    .displayTitle()
                    .uppercase(),
                style =
                    typography.overline.copy(
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                    ),
                color = parseColour(request.show.card.coverColor) ?: colors.pink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                episodeTitle(request),
                style = typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp),
                color = colors.paper,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                DateFormat.getTimeFormat(context).format(Date(nowMs)),
                style = typography.title.copy(fontSize = 22.sp, lineHeight = 28.sp, fontFeatureSettings = "tnum"),
                color = colors.paper,
            )
            val server = state.server
            val serverName = shownServerName(server.server.name, server.source.name)
            Text(
                if (serverName == null) {
                    stringResource(
                        R.string.player_stream_line_source,
                        server.source.name,
                        state.height(answered),
                        editionName(server.server.edition),
                    )
                } else {
                    stringResource(
                        R.string.player_stream_line,
                        server.source.name,
                        serverName,
                        state.height(answered),
                        editionName(server.server.edition),
                    )
                },
                style = typography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = colors.textMuted,
            )
        }
    }
}

/**
 * The episode as stretches, with what has played filled in, a head at [headMs], and while scrubbing a mark at [fromMs].
 * Under it, the names of the recap, opening, ending and preview.
 */
@Composable
private fun SegmentBar(
    bars: List<Stretch>,
    positionMs: Long,
    headMs: Long,
    durationMs: Long,
    fromMs: Long?,
    focused: Boolean,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val position = stringResource(R.string.player_position)
    val time = formatPlaybackTime(headMs)
    Column(
        modifier.semantics {
            contentDescription = position
            stateDescription = time
        },
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(BarRow), contentAlignment = Alignment.CenterStart) {
            val width = maxWidth
            Row(
                Modifier.fillMaxWidth().height(if (focused) BarFocused else BarResting),
                horizontalArrangement = Arrangement.spacedBy(BarGap),
            ) {
                // An unknown length still shows an empty track.
                val track = bars.ifEmpty { listOf(Stretch(null, 0, 1)) }
                for (stretch in track) {
                    val length = (stretch.endMs - stretch.startMs).coerceAtLeast(1)
                    val played = ((positionMs - stretch.startMs).toFloat() / length).coerceIn(0f, 1f)
                    val fill =
                        if (stretch.kind ==
                            null
                        ) {
                            colors.paper.copy(alpha = PLAIN_FILL_ALPHA)
                        } else {
                            PartColor.copy(alpha = PART_FILL_ALPHA)
                        }
                    Box(
                        Modifier
                            .weight(length.toFloat())
                            .fillMaxHeight()
                            .background(fill, RoundedCornerShape(BarRadius)),
                    ) {
                        if (durationMs > 0 && played > 0f) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(played).background(colors.pink, RoundedCornerShape(BarRadius)))
                        }
                    }
                }
            }
            if (durationMs > 0) {
                if (fromMs != null) {
                    Box(
                        Modifier
                            .offset(x = at(width, fromMs, durationMs) - 1.dp)
                            .size(2.dp, FromMark)
                            .background(colors.paper.copy(alpha = FROM_MARK_ALPHA)),
                    )
                }
                val head = at(width, headMs, durationMs)
                if (focused) {
                    Box(
                        Modifier
                            .offset(
                                x = head - HeadRing / 2,
                            ).size(HeadRing)
                            .background(Color.White.copy(alpha = HEAD_RING_ALPHA), CircleShape),
                    )
                }
                Box(Modifier.offset(x = head - Head / 2).size(Head).background(Color.White, CircleShape))
            }
        }
        if (bars.any { it.kind != null }) {
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(BarGap)) {
                for (stretch in bars) {
                    Text(
                        stretch.kind?.let { partName(it) }.orEmpty(),
                        style = NeoTheme.typography.caption.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold),
                        color = PartColor.copy(alpha = PART_LABEL_ALPHA),
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.weight((stretch.endMs - stretch.startMs).coerceAtLeast(1).toFloat()),
                    )
                }
            }
        }
    }
}

/** How far along a bar [width] wide [ms] sits. */
private fun at(
    width: Dp,
    ms: Long,
    durationMs: Long,
) = width * (ms.toFloat() / durationMs).coerceIn(0f, 1f)

/** Where [headMs] is of the length, and the part it's in, with when the episode ends on the right. */
@Composable
private fun TimeLine(
    bars: List<Stretch>,
    headMs: Long,
    durationMs: Long,
    nowMs: Long,
    speed: Float,
    named: Boolean,
) {
    val colors = NeoTheme.colors
    val style = NeoTheme.typography.timecode.copy(lineHeight = 20.sp)
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        val head = formatPlaybackTime(headMs)
        val text =
            when {
                durationMs <= 0 -> head
                named -> stringResource(R.string.player_time_part, head, formatPlaybackTime(durationMs), partName(bars.at(headMs)?.kind))
                else -> stringResource(R.string.player_time, head, formatPlaybackTime(durationMs))
            }
        Text(text, style = style, color = colors.paper)
        endsAtMs(nowMs, headMs, durationMs, speed)?.let {
            Text(
                stringResource(R.string.player_ends, DateFormat.getTimeFormat(context).format(Date(it))),
                style = style,
                color = colors.textMuted,
            )
        }
    }
}

@Composable
private fun partName(kind: SegmentKind?) =
    stringResource(
        when (kind) {
            null -> R.string.player_part_episode
            SegmentKind.Recap -> R.string.player_part_recap
            SegmentKind.Opening -> R.string.player_part_opening
            SegmentKind.Ending -> R.string.player_part_ending
            SegmentKind.Preview -> R.string.player_part_preview
        },
    )

/** Play or pause, the episodes drawer, what opens the side panel, and the Next card when there's an episode after this. */
@Composable
private fun Buttons(
    height: Int,
    request: PlayRequest,
    next: UpNextEpisode?,
    onNext: () -> Unit,
    playback: Playback,
    controls: ControlsViewModel,
    playPause: FocusRequester,
    pills: Map<PanelTab, FocusRequester>,
    openPanel: (PanelTab) -> Unit,
    openEpisodes: (() -> Unit)?,
    episodesPill: FocusRequester,
    modifier: Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(start = SideMargin, end = SideMargin, bottom = EdgeMargin).height(ButtonsHeight),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val playing = playback.playing
        NeoIconButton(
            if (playing) NeoIcons.Pause else NeoIcons.Play,
            stringResource(if (playing) R.string.player_pause else R.string.player_play),
            {
                if (playback.playing) playback.pause() else playback.play()
                controls.touched(playback.playing)
            },
            Modifier.focusRequester(playPause).testTag(PLAYER_PLAY_PAUSE_TAG),
        )
        if (openEpisodes != null) {
            Pill(stringResource(R.string.player_episodes), NeoIcons.Episodes, openEpisodes, Modifier.focusRequester(episodesPill))
        } else {
            DimmedPill(stringResource(R.string.player_episodes), NeoIcons.Episodes)
        }
        Pill(
            stringResource(R.string.player_audio_subtitles),
            NeoIcons.Subtitles,
            { openPanel(PanelTab.Tracks) },
            Modifier.focusRequester(pills.getValue(PanelTab.Tracks)),
        )
        Pill(
            stringResource(R.string.player_quality, height),
            null,
            { openPanel(PanelTab.Quality) },
            Modifier.focusRequester(pills.getValue(PanelTab.Quality)),
        )
        Pill(
            stringResource(R.string.player_speed, formatSpeed(playback.speed)),
            null,
            { openPanel(PanelTab.Speed) },
            Modifier.focusRequester(pills.getValue(PanelTab.Speed)),
        )
        Spacer(Modifier.weight(1f))
        next?.let { NextCard(request, it, onNext) }
    }
}

@Composable
private fun Pill(
    text: String,
    icon: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    NeoSurface(onClick, CircleShape, NeoTheme.dimensions.focusScaleButton, modifier.height(PillHeight)) {
        Row(
            Modifier.fillMaxHeight().padding(horizontal = PillPadding),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(18.dp)) }
            Text(text, style = NeoTheme.typography.label.copy(fontSize = 14.sp))
        }
    }
}

@Composable
private fun DimmedPill(
    text: String,
    icon: ImageVector?,
) {
    val colors = NeoTheme.colors
    Row(
        Modifier
            .alpha(DIMMED_ALPHA)
            .height(PillHeight)
            .background(colors.fillTonal, CircleShape)
            .padding(horizontal = PillPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = colors.paper, modifier = Modifier.size(18.dp)) }
        Text(text, style = NeoTheme.typography.label.copy(fontSize = 14.sp), color = colors.paper)
    }
}

/** The next episode's still and title. Pressing it plays the episode (ADR 0054). */
@Composable
private fun NextCard(
    request: PlayRequest,
    next: UpNextEpisode,
    onNext: () -> Unit,
) {
    NeoSurface(onNext, RoundedCornerShape(12.dp), NeoTheme.dimensions.focusScaleButton, Modifier.testTag(PLAYER_NEXT_TAG)) {
        Row(
            Modifier.height(ButtonsHeight).padding(start = 4.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Art(request, next, Modifier.size(NextThumbWidth, NextThumbHeight), radius = 8, ghost = false)
            Column {
                Text(
                    stringResource(R.string.player_next).uppercase(),
                    style = NeoTheme.typography.caption.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold),
                    color = LocalContentColor.current.copy(alpha = NEXT_LABEL_ALPHA),
                )
                Text(
                    next.title?.let { stringResource(R.string.streams_episode_titled, next.number, it) }
                        ?: stringResource(R.string.streams_episode, next.number),
                    style = NeoTheme.typography.label.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = NextTitleWidth),
                )
            }
        }
    }
}

/** The time a scrub would jump to and how far, over its spot on the bar. There's no frame: streams carry no thumbnails. */
@Composable
private fun BoxScope.ScrubReadout(
    targetMs: Long,
    jumpMs: Long,
    durationMs: Long,
    onTop: (windowY: Float) -> Unit,
) {
    val colors = NeoTheme.colors
    BoxWithConstraints(Modifier.matchParentSize()) {
        val track = maxWidth - SideMargin * 2
        val centre = SideMargin + if (durationMs > 0) at(track, targetMs, durationMs) else 0.dp
        val left = (centre - ScrubWidth / 2).coerceIn(SideMargin, maxWidth - SideMargin - ScrubWidth)
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .offset(x = left)
                .padding(bottom = ScrubAbove)
                .width(ScrubWidth)
                .onGloballyPositioned { onTop(it.positionInWindow().y) }
                .testTag(PLAYER_SCRUB_TAG),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                formatPlaybackTime(targetMs),
                style =
                    NeoTheme.typography.title.copy(
                        fontSize = 20.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum",
                    ),
                color = colors.paper,
            )
            Text(
                stringResource(R.string.player_scrub_jump, formatJump(jumpMs)),
                style = NeoTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold),
                color = colors.textMuted,
                modifier = Modifier.padding(start = 6.dp, bottom = 2.dp),
            )
        }
    }
}

@Composable
private fun ScrubHints(
    fromMs: Long,
    modifier: Modifier,
) {
    Row(modifier.padding(bottom = EdgeMargin), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Hint(stringResource(R.string.player_key_ok), stringResource(R.string.player_hint_jump))
        Hint(stringResource(R.string.player_key_back), stringResource(R.string.player_hint_stay, formatPlaybackTime(fromMs)))
        Hint(stringResource(R.string.player_key_hold), stringResource(R.string.player_hint_faster))
    }
}

@Composable
private fun Hint(
    key: String,
    does: String,
) {
    val style = NeoTheme.typography.caption
    val color = NeoTheme.colors.paper.copy(alpha = HINT_ALPHA)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(key, style = style.copy(fontWeight = FontWeight.Bold), color = color)
        Text(does, style = style, color = color)
    }
}

/** Quick presses of Left or Right while the controls are hidden: how far they've gone in all, over a slim bar. */
@Composable
private fun Nudge(
    nudgeMs: Long,
    bars: List<Stretch>,
    positionMs: Long,
    durationMs: Long,
    modifier: Modifier,
) {
    Column(modifier.padding(start = SideMargin, end = SideMargin, bottom = BarAlone).testTag(PLAYER_NUDGE_TAG)) {
        Text(
            stringResource(R.string.player_nudge, if (nudgeMs < 0) "−" else "+", abs(nudgeMs) / 1000),
            style = NeoTheme.typography.timecode.copy(lineHeight = 20.sp),
            color = NeoTheme.colors.paper,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        SegmentBar(bars, positionMs, positionMs, durationMs, fromMs = null, focused = false, modifier = Modifier)
    }
}
