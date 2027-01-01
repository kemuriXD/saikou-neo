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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Tracks
import androidx.tv.material3.Text
import ani.saikou.neo.extension.api.Quality
import ani.saikou.neo.extension.api.Stream
import ani.saikou.neo.shared.playback.ControlsViewModel
import ani.saikou.neo.shared.playback.FoundStream
import ani.saikou.neo.shared.playback.PanelTab
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.shared.playback.PlayerState
import ani.saikou.neo.shared.playback.Stretch
import ani.saikou.neo.shared.playback.formatPlaybackTime
import ani.saikou.neo.shared.playback.formatSpeed
import ani.saikou.neo.shared.playback.stretches
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.details.format
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoIconButton
import ani.saikou.neo.tv.ui.NeoIcons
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
private val TopMargin = 34.dp
private val ButtonsBottom = 21.dp
private val BarBottom = 78.dp
private val BarFocused = 8.dp
private val BarResting = 5.dp
private val BarGap = 3.dp
private val BarRadius = 4.dp
private val BarRow = 24.dp
private val Head = 14.dp
private val HeadFocused = 22.dp
private val FromMark = 20.dp
private val ButtonGap = 10.dp
private val BubbleGap = 10.dp
private val BubbleWidth = 120.dp
private val BubblePaddingX = 12.dp
private val BubblePaddingY = 5.dp
private val TitleBox = DpSize(260.dp, 40.dp)
private const val TRACK_ALPHA = 0.25f
private const val FROM_MARK_ALPHA = 0.6f
private const val BUBBLE_ALPHA = 0.9f

// How often the time on screen is read from the player while it shows.
private const val TICK_MS = 250L

private val VideoKeys = setOf(Key.MediaFastForward, Key.MediaRewind, Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause)

/**
 * The remote's controls over the playing video. Hidden, OK or Down shows them without pausing, and Left or Right
 * seek 10 s with a slim line. Shown, they sit on play. Holding Left or Right picks a spot to jump to: OK jumps there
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
    // What opened the panel or the drawer, for focus to go back to.
    var opener by remember { mutableStateOf<FocusRequester?>(null) }
    val episodes = request.episodes?.takeIf { it.canSwitch }
    val covered = shown.panel != null || shown.episodes
    // The panel and the drawer take focus themselves, and give it back to the button that opened them.
    LaunchedEffect(shown.shown, covered, resting) {
        if (covered || resting) return@LaunchedEffect
        // Holding Left or Right brings them up on the bar, where the spot is picked.
        val from = opener ?: if (shown.scrub != null) bar else playPause
        if (shown.shown) from.requestFocus() else root.requestFocus()
        opener = null
    }
    // One left open would come back over the next stream.
    DisposableEffect(controls) {
        onDispose {
            if (controls.state.value.panel != null) controls.closePanel(playing = false)
            if (controls.state.value.episodes) controls.closeEpisodes(playing = false)
        }
    }

    fun openPanel(tab: PanelTab) {
        opener = pills.getValue(tab)
        controls.openPanel(tab)
    }

    fun openEpisodes() {
        opener = episodesPill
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
        if (event.key == wokeBy) {
            // The rest of a press that brought the buttons up isn't for the one that took focus.
            val rest = event.type == KeyEventType.KeyUp || event.nativeKeyEvent.repeatCount > 0
            if (event.type == KeyEventType.KeyUp || !rest) wokeBy = null
            if (rest) return true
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
                            wokeBy = event.key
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
                    if (shown.shown) opener = bar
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
                // Before the Resume button there, as every button carries on.
                if (resting || it.key == wokeBy) onKey(it) else false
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
                PausedAWhile(request, positionMs, durationMs)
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
                Box(Modifier.matchParentSize().background(controlsScrim()).testTag(PLAYER_CONTROLS_TAG))
                TopStrip(request, nowMs, Modifier.align(Alignment.TopStart))
                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = SideMargin, end = SideMargin, bottom = BarBottom)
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
                    TimeLine(headMs, durationMs)
                }
                if (scrub == null) {
                    Buttons(
                        state.next != null,
                        actions.onNext,
                        ::seek,
                        playback,
                        onTouched = { controls.touched(playback.playing) },
                        bar,
                        playPause,
                        pills,
                        ::openPanel,
                        // With no other episode to go to, there's nothing for it to open.
                        (::openEpisodes).takeIf { episodes != null },
                        episodesPill,
                        Modifier.align(Alignment.BottomStart),
                    )
                } else {
                    ScrubTime(scrub.targetMs, durationMs) { scrubTop = it }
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
private fun controlsScrim(): Brush {
    val scrim = NeoTheme.colors.scrimPlayer
    return Brush.verticalGradient(
        0f to scrim.copy(alpha = 0.7f),
        0.25f to scrim.copy(alpha = 0f),
        0.5f to scrim.copy(alpha = 0f),
        1f to scrim.copy(alpha = 0.92f),
    )
}

/** The show and episode on the left, and the clock on the right. */
@Composable
private fun TopStrip(
    request: PlayRequest,
    nowMs: Long,
    modifier: Modifier,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    Row(
        modifier.fillMaxWidth().padding(start = SideMargin, end = SideMargin, top = TopMargin),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PlayerTitle(request, TitleBox, typography.title)
            Text(
                episodeTitle(request),
                style = typography.caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            DateFormat.getTimeFormat(LocalContext.current).format(Date(nowMs)),
            style = typography.label.copy(fontFeatureSettings = "tnum"),
            color = colors.textPrimary,
        )
    }
}

/**
 * The episode as stretches, with what has played filled in, a head at [headMs], and while scrubbing a mark at [fromMs].
 * The opening and the other parts have a gap at each end.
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
                    Box(
                        Modifier
                            .weight(length.toFloat())
                            .fillMaxHeight()
                            .background(colors.textPrimary.copy(alpha = TRACK_ALPHA), RoundedCornerShape(BarRadius)),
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
                val size = if (focused) HeadFocused else Head
                Box(Modifier.offset(x = head - size / 2).size(size).background(colors.focusFill, CircleShape))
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

/** Where [headMs] is, with how long is left on the right. */
@Composable
private fun TimeLine(
    headMs: Long,
    durationMs: Long,
) {
    val colors = NeoTheme.colors
    val style = NeoTheme.typography.label.copy(fontFeatureSettings = "tnum")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(formatPlaybackTime(headMs), style = style, color = colors.textPrimary)
        if (durationMs > 0) {
            Text(
                stringResource(R.string.player_left, formatPlaybackTime((durationMs - headMs).coerceAtLeast(0))),
                style = style,
                color = colors.textPrimary,
            )
        }
    }
}

/** Play or pause, ten seconds back and on, and the next episode. On the right, what opens the episodes and the side panel. */
@Composable
private fun Buttons(
    hasNext: Boolean,
    onNext: () -> Unit,
    onSeek: (forward: Boolean) -> Unit,
    playback: Playback,
    onTouched: () -> Unit,
    bar: FocusRequester,
    playPause: FocusRequester,
    pills: Map<PanelTab, FocusRequester>,
    openPanel: (PanelTab) -> Unit,
    openEpisodes: (() -> Unit)?,
    episodesPill: FocusRequester,
    modifier: Modifier,
) {
    Row(
        modifier.fillMaxWidth().padding(start = SideMargin, end = SideMargin, bottom = ButtonsBottom),
        horizontalArrangement = Arrangement.spacedBy(ButtonGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val toBar = Modifier.focusProperties { up = bar }
        val playing = playback.playing
        NeoIconButton(
            if (playing) NeoIcons.Pause else NeoIcons.Play,
            stringResource(if (playing) R.string.player_pause else R.string.player_play),
            {
                if (playback.playing) playback.pause() else playback.play()
                onTouched()
            },
            toBar.focusRequester(playPause).testTag(PLAYER_PLAY_PAUSE_TAG),
        )
        NeoIconButton(NeoIcons.BackTen, stringResource(R.string.player_back_ten), { onSeek(false) }, toBar)
        NeoIconButton(NeoIcons.ForwardTen, stringResource(R.string.player_forward_ten), { onSeek(true) }, toBar)
        if (hasNext) NeoIconButton(NeoIcons.Next, stringResource(R.string.player_next), onNext, toBar.testTag(PLAYER_NEXT_TAG))
        Spacer(Modifier.weight(1f))
        if (openEpisodes != null) {
            NeoButton(stringResource(R.string.player_episodes), openEpisodes, toBar.focusRequester(episodesPill), NeoIcons.Episodes)
        }
        NeoButton(
            stringResource(R.string.player_audio_subtitles),
            { openPanel(PanelTab.Tracks) },
            toBar.focusRequester(pills.getValue(PanelTab.Tracks)),
            NeoIcons.Subtitles,
        )
        NeoButton(
            stringResource(R.string.player_panel_quality),
            { openPanel(PanelTab.Quality) },
            toBar.focusRequester(pills.getValue(PanelTab.Quality)),
            NeoIcons.Settings,
        )
        // Any speed but normal shows, so it's never a surprise.
        NeoButton(
            if (playback.speed == 1f) {
                stringResource(R.string.player_panel_speed)
            } else {
                stringResource(R.string.player_speed, formatSpeed(playback.speed))
            },
            { openPanel(PanelTab.Speed) },
            toBar.focusRequester(pills.getValue(PanelTab.Speed)),
            NeoIcons.Speed,
        )
    }
}

/** The time a scrub would jump to, over its spot on the bar. There's no frame: streams carry no thumbnails. */
@Composable
private fun BoxScope.ScrubTime(
    targetMs: Long,
    durationMs: Long,
    onTop: (windowY: Float) -> Unit,
) {
    val colors = NeoTheme.colors
    val timeLine =
        with(LocalDensity.current) {
            NeoTheme.typography.label.lineHeight
                .toDp()
        }
    BoxWithConstraints(Modifier.matchParentSize()) {
        val track = maxWidth - SideMargin * 2
        val centre = SideMargin + if (durationMs > 0) at(track, targetMs, durationMs) else 0.dp
        val left = (centre - BubbleWidth / 2).coerceIn(SideMargin - BubbleWidth / 4, maxWidth - SideMargin - BubbleWidth * 3 / 4)
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .offset(x = left)
                .padding(bottom = BarBottom + timeLine + BarRow + BubbleGap)
                .width(BubbleWidth)
                .onGloballyPositioned { onTop(it.positionInWindow().y) }
                .testTag(PLAYER_SCRUB_TAG),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                formatPlaybackTime(targetMs),
                style = NeoTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = colors.textPrimary,
                modifier =
                    Modifier
                        .background(colors.bgPlayer.copy(alpha = BUBBLE_ALPHA), CircleShape)
                        .padding(horizontal = BubblePaddingX, vertical = BubblePaddingY),
            )
        }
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
    Column(modifier.padding(start = SideMargin, end = SideMargin, bottom = BarBottom).testTag(PLAYER_NUDGE_TAG)) {
        Text(
            stringResource(R.string.player_nudge, if (nudgeMs < 0) "−" else "+", abs(nudgeMs) / 1000),
            style = NeoTheme.typography.timecode.copy(lineHeight = 20.sp),
            color = NeoTheme.colors.paper,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        SegmentBar(bars, positionMs, positionMs, durationMs, fromMs = null, focused = false, modifier = Modifier)
    }
}
