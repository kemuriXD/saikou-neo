package ani.saikou.neo.tv.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import ani.saikou.neo.extension.api.Stream
import ani.saikou.neo.shared.account.ShownNotice
import ani.saikou.neo.shared.home.daysSince
import ani.saikou.neo.shared.playback.ControlsViewModel
import ani.saikou.neo.shared.playback.FailReason
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.shared.playback.PlayServer
import ani.saikou.neo.shared.playback.PlayerError
import ani.saikou.neo.shared.playback.PlayerPhase
import ani.saikou.neo.shared.playback.PlayerState
import ani.saikou.neo.shared.playback.SegmentKind
import ani.saikou.neo.shared.playback.formatPlaybackTime
import ani.saikou.neo.shared.playback.shownServerName
import ani.saikou.neo.shared.playback.upNextAtMs
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.details.editionName
import ani.saikou.neo.tv.details.failReasonText
import ani.saikou.neo.tv.home.displayTitle
import ani.saikou.neo.tv.home.parseColour
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.BlurTransformation
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoDialogButton
import ani.saikou.neo.tv.ui.NeoDialogButtons
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NoticeActions
import ani.saikou.neo.tv.ui.ReportThisButton
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.transformations
import kotlinx.coroutines.delay
import java.util.TimeZone

internal const val PLAYER_STARTING_TAG = "player-starting"
internal const val PLAYER_STOPPED_TAG = "player-stopped"
internal const val PLAYER_CHOOSE_TAG = "player-choose"
internal const val PLAYER_TRY_NEXT_TAG = "player-try-next"
internal const val PLAYER_TRY_AGAIN_TAG = "player-try-again"
internal const val PLAYER_RESUME_TAG = "player-resume"
internal const val PLAYER_RESUME_FROM_TAG = "player-resume-from"
internal const val PLAYER_START_OVER_TAG = "player-start-over"
internal const val PLAYER_STARTS_AT_TAG = "player-starts-at"

/** What the player tells its ViewModel, and Choose another server, which goes back to the streams page. */
internal data class PlayerActions(
    val onResume: () -> Unit = {},
    val onStartOver: () -> Unit = {},
    val onStarted: () -> Unit = {},
    val onFailed: (PlayerError, positionMs: Long) -> Unit = { _, _ -> },
    val onTryNext: () -> Unit = {},
    val onTryAgain: () -> Unit = {},
    val onChooseAnother: () -> Unit = {},
    val onQuality: (height: Int, positionMs: Long) -> Unit = { _, _ -> },
    val onAudio: (audio: Int, positionMs: Long) -> Unit = { _, _ -> },
    val onServer: (PlayServer, positionMs: Long) -> Unit = { _, _ -> },
    val onEpisode: (Int) -> Unit = {},
    // Back while an episode waits on "Update AniList as you watch?", which asks it (ADR 0053).
    val onLeave: () -> Unit = {},
    // Its answer, or null for Back on it.
    val onAnswer: (update: Boolean?) -> Unit = {},
    // The Next card, or Play on Up next (ADR 0054).
    val onNext: () -> Unit = {},
    // The video got to where Up next shows.
    val onUpNext: () -> Unit = {},
    val onWatchCredits: () -> Unit = {},
    // Where the video is, a few times a second. Gives where to jump to when a part skips on its own (#76).
    val onAt: (positionMs: Long, durationMs: Long) -> Long? = { _, _ -> null },
    // OK on Skip opening or Skip ending: where to jump to.
    val onSkip: () -> Long? = { null },
)

// From the design.
private val StartingLeft = 58.dp
private val StartingTop = 128.dp
private val StartingWidth = 470.dp
private val GhostLeft = 30.dp
private val GhostTop = 40.dp
private val StoppedWidth = 420.dp
private val StoppedPadding = 28.dp
private val StoppedRadius = 20.dp
private val StepMark = 20.dp
private const val GHOST_ALPHA = 0.07f
private const val BACKDROP_ALPHA = 0.6f
private const val STOPPED_SCRIM = 0.6f
private const val STARTING_SCRIM_LEFT = 0.85f
private const val STARTING_SCRIM_RIGHT = 0.5f
private const val STOPPED_FILL = 0.96f
private const val BODY_ALPHA = 0.8f
private val ResumeWidth = 440.dp
private val ResumePadding = 24.dp
private val ResumeRadius = 22.dp
private val ResumeStillHeight = 160.dp
private val ResumeStillRadius = 14.dp
private const val RESUME_SCRIM = 0.85f
private const val SUBTITLE_ALPHA = 0.72f
private const val UP_NEXT_CHECK_MS = 500L
private const val SKIP_CHECK_MS = 500L

// The art is blurred at this size and stretched to fill the screen, which stays soft and costs little.
private const val BACKDROP_WIDTH = 320
private const val BACKDROP_HEIGHT = 180
private const val BACKDROP_BLUR = 3

/**
 * The player for [request]: the video full screen, with the show's blurred art and what's happening while it starts,
 * and a dialog when the server stops answering. Once it plays, the remote's [controls] work [playback]. [video] draws
 * the player, with subtitles kept above the given window line while the controls are open, and [looks] are the
 * subtitle looks the side panel offers.
 */
@Composable
internal fun PlayerScreen(
    state: PlayerState<Stream>,
    request: PlayRequest,
    actions: PlayerActions,
    playback: Playback,
    controls: ControlsViewModel,
    video: @Composable (subtitlesAbove: Float?) -> Unit,
    modifier: Modifier = Modifier,
    looks: Looks = Looks(),
    notice: ShownNotice? = null,
    noticeActions: NoticeActions = NoticeActions(),
) {
    val scrim = NeoTheme.colors.scrimPlayer
    // Where the open controls start, in the window, for subtitles to stay above.
    var subtitlesAbove by remember { mutableStateOf<Float?>(null) }
    // Back leaves through onLeave, which can ask first and knows the episode playing. First, so the controls' own Back
    // still closes them first.
    BackHandler(enabled = state.askAniList == null, onBack = actions.onLeave)
    val upNext = state.upNext.takeIf { state.phase is PlayerPhase.Playing }
    val next = state.next
    if (next != null && state.phase is PlayerPhase.Playing) {
        WatchForUpNext(state, playback, actions.onUpNext)
    }
    if (state.phase is PlayerPhase.Playing) WatchForSkip(playback, actions.onAt)
    Box(
        modifier
            .fillMaxSize()
            .background(scrim)
            .onKeyEvent { mediaKey(it, upNext != null && next != null, playback, controls, actions.onNext) },
    ) {
        // One place for the video, so shrinking it for Up next keeps the same player view.
        Box(
            if (upNext == null) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .padding(start = UpNextVideoLeft, top = UpNextVideoTop)
                    .size(UpNextVideoWidth, UpNextVideoHeight)
                    .clip(RoundedCornerShape(UpNextVideoRadius))
            },
        ) {
            video(subtitlesAbove.takeIf { state.phase is PlayerPhase.Playing && upNext == null })
        }
        when (val phase = state.phase) {
            is PlayerPhase.Resume -> {
                Backdrop(request, SolidColor(scrim.copy(alpha = RESUME_SCRIM)))
                Resume(phase, request, actions)
            }

            is PlayerPhase.Starting -> {
                if (!phase.quiet) {
                    Backdrop(
                        request,
                        Brush.horizontalGradient(listOf(scrim.copy(alpha = STARTING_SCRIM_LEFT), scrim.copy(alpha = STARTING_SCRIM_RIGHT))),
                    )
                    Starting(state, phase, request, actions.onChooseAnother)
                }
            }

            is PlayerPhase.Stopped -> {
                Backdrop(request, SolidColor(scrim.copy(alpha = STOPPED_SCRIM)))
                Stopped(state.server, phase, request, actions)
            }

            is PlayerPhase.Playing -> {
                if (upNext != null && next != null) {
                    LaunchedEffect(Unit) { controls.hide() }
                    UpNextScreen(
                        request,
                        next,
                        upNext,
                        endingPlaying(state, playback),
                        actions.onNext,
                        actions.onWatchCredits,
                        actions.onLeave,
                        notice,
                        noticeActions,
                    )
                    BackHandler(enabled = state.askAniList == null, onBack = actions.onWatchCredits)
                } else {
                    PlayerControls(state, phase.answered, request, actions, playback, controls, looks) { subtitlesAbove = it }
                }
            }
        }
        state.askAniList?.let { episode ->
            LaunchedEffect(Unit) { playback.pause() }
            AskAniList(request.show.card.displayTitle(), episode) { actions.onAnswer(it) }
            BackHandler { actions.onAnswer(null) }
        }
    }
}

private val MediaKeys = setOf(Key.MediaFastForward, Key.MediaRewind, Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause)

/**
 * The remote's media keys, for whatever the player screen under it didn't take. Left to fall through, Android sends them to
 * another app's media button receiver (#497), so every one is taken here. With Up next showing, the seek keys seek the small
 * video and Play or Play/Pause plays the next episode, as pressing Play does. Pause only keeps the key in the app.
 */
private fun mediaKey(
    event: KeyEvent,
    upNextShows: Boolean,
    playback: Playback,
    controls: ControlsViewModel,
    onNext: () -> Unit,
): Boolean {
    if (event.key !in MediaKeys) return false
    if (!upNextShows || event.type != KeyEventType.KeyDown) return true
    when (event.key) {
        Key.MediaFastForward, Key.MediaRewind -> {
            val to = playback.positionMs + controls.nudge(event.key == Key.MediaFastForward)
            playback.seekTo(to.coerceIn(0, playback.durationMs.takeIf { it > 0 } ?: Long.MAX_VALUE))
        }

        Key.MediaPlayPause, Key.MediaPlay -> {
            if (event.nativeKeyEvent.repeatCount == 0) onNext()
        }
    }
    return true
}

/** Tells [onReached] once the video gets to where Up next shows, checking a few times a second. */
@Composable
private fun WatchForUpNext(
    state: PlayerState<Stream>,
    playback: Playback,
    onReached: () -> Unit,
) {
    val reached by rememberUpdatedState(onReached)
    LaunchedEffect(state.segments, state.upNext == null) {
        if (state.upNext != null) return@LaunchedEffect
        while (true) {
            val at = upNextAtMs(state.segments, playback.durationMs)
            if (at != null && playback.positionMs >= at) reached()
            delay(UP_NEXT_CHECK_MS)
        }
    }
}

/** Tells [onAt] where the video is a few times a second, and jumps where it says. */
@Composable
private fun WatchForSkip(
    playback: Playback,
    onAt: (positionMs: Long, durationMs: Long) -> Long?,
) {
    val at by rememberUpdatedState(onAt)
    LaunchedEffect(Unit) {
        while (true) {
            at(playback.positionMs, playback.durationMs)?.let(playback::seekTo)
            delay(SKIP_CHECK_MS)
        }
    }
}

/** Whether the ending is what's playing, as far as the episode's parts are known. */
private fun endingPlaying(
    state: PlayerState<Stream>,
    playback: Playback,
) = state.segments.any { it.kind == SegmentKind.Ending && playback.positionMs in it.startMs until it.endMs }

/** The show's art, blurred, under [scrim]. */
@Composable
private fun BoxScope.Backdrop(
    request: PlayRequest,
    scrim: Brush,
) {
    val art = request.art
    if (art != null) {
        val context = LocalPlatformContext.current
        AsyncImage(
            model =
                remember(art) {
                    ImageRequest
                        .Builder(context)
                        .data(art)
                        // Its own key, or Coil hands back the sharp copy Details already loaded.
                        .memoryCacheKey("$art#backdrop")
                        .size(BACKDROP_WIDTH, BACKDROP_HEIGHT)
                        .transformations(BlurTransformation(BACKDROP_BLUR))
                        .build()
                },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize().alpha(BACKDROP_ALPHA),
        )
    }
    Box(Modifier.matchParentSize().background(scrim))
}

@Composable
private fun BoxScope.Starting(
    state: PlayerState<Stream>,
    phase: PlayerPhase.Starting<Stream>,
    request: PlayRequest,
    onChooseAnother: () -> Unit,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val choose = remember { FocusRequester() }
    LaunchedEffect(Unit) { choose.requestFocus() }
    val server = state.server
    Text(
        request.episode.toString().padStart(2, '0'),
        style = typography.display.copy(fontSize = 300.sp, lineHeight = 300.sp, letterSpacing = (-14).sp),
        color = colors.paper.copy(alpha = GHOST_ALPHA),
        modifier = Modifier.padding(start = GhostLeft, top = GhostTop),
    )
    Column(
        Modifier.padding(start = StartingLeft, top = StartingTop).width(StartingWidth).testTag(PLAYER_STARTING_TAG),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            request.show.card
                .displayTitle()
                .uppercase(),
            style = typography.overline.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
            color = parseColour(request.show.card.coverColor) ?: colors.pink,
        )
        Text(episodeTitle(request), style = typography.headline.copy(fontSize = 34.sp, lineHeight = 40.sp), color = colors.paper)
        Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Step(done = true, pluralStringResource(R.plurals.player_found, server.sourceServers, server.source.name, server.sourceServers))
            val answered = phase.answered
            if (answered == null) {
                Step(done = false, stringResource(R.string.player_asking, server.server.name))
            } else {
                Step(
                    done = true,
                    stringResource(
                        R.string.player_answered,
                        server.server.name,
                        state.height(answered),
                        editionName(server.server.edition),
                    ),
                )
                Step(done = false, stringResource(R.string.player_buffering))
            }
        }
        NeoButton(
            stringResource(R.string.player_choose_another),
            onChooseAnother,
            Modifier.padding(top = 14.dp).focusRequester(choose).testTag(PLAYER_CHOOSE_TAG),
        )
        // Where it stopped, as the resume question and the stop notice say, and a resume that rewinds says so (#768).
        if (state.stoppedAtMs > 0) {
            Text(
                stringResource(
                    if (state.rewound) R.string.player_starts_before else R.string.player_starts_at,
                    formatPlaybackTime(state.stoppedAtMs),
                ),
                style = typography.caption,
                color = colors.textFaint,
                modifier = Modifier.padding(top = 6.dp).testTag(PLAYER_STARTS_AT_TAG),
            )
        }
        if (state.willTryNext) {
            Text(
                stringResource(R.string.player_auto_next, server.server.name),
                style = typography.caption,
                color = colors.textFaint,
                modifier = Modifier.padding(top = if (state.stoppedAtMs > 0) 0.dp else 6.dp),
            )
        }
    }
}

/** Asks whether to carry on from where this TV stopped, start over, or go back for another server. Resume has focus. */
@Composable
private fun BoxScope.Resume(
    phase: PlayerPhase.Resume,
    request: PlayRequest,
    actions: PlayerActions,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val resume = remember { FocusRequester() }
    LaunchedEffect(Unit) { resume.requestFocus() }
    val at = formatPlaybackTime(phase.atMs)
    Column(
        Modifier
            .align(Alignment.Center)
            .width(ResumeWidth)
            .background(colors.surface, RoundedCornerShape(ResumeRadius))
            .padding(ResumePadding)
            .testTag(PLAYER_RESUME_TAG),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val still = request.progress?.still ?: request.art
        if (still != null) {
            AsyncImage(
                model = still,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(ResumeStillHeight)
                        .clip(RoundedCornerShape(ResumeStillRadius))
                        .background(colors.surfaceRaised),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(episodeTitle(request), style = typography.titleLarge.copy(fontSize = 22.sp, lineHeight = 28.sp), color = colors.paper)
            Text(
                stoppedWhen(at, request.progress?.savedAt),
                style = typography.body,
                color = colors.paper.copy(alpha = SUBTITLE_ALPHA),
            )
        }
        NeoDialogButtons(Modifier.padding(top = 4.dp)) {
            NeoDialogButton(
                stringResource(R.string.player_resume_from, at),
                actions.onResume,
                Modifier.focusRequester(resume).testTag(PLAYER_RESUME_FROM_TAG),
                icon = NeoIcons.Play,
            )
            NeoDialogButton(
                stringResource(R.string.player_start_over),
                actions.onStartOver,
                Modifier.testTag(PLAYER_START_OVER_TAG),
            )
            NeoDialogButton(stringResource(R.string.player_choose_another), actions.onChooseAnother, Modifier.testTag(PLAYER_CHOOSE_TAG))
        }
    }
}

/** "You stopped at 12:04, 2 days ago", or without the day when the time it was saved isn't known. */
@Composable
private fun stoppedWhen(
    at: String,
    savedAt: Long?,
): String {
    savedAt ?: return stringResource(R.string.player_resume_stopped, at)
    val nowMs = System.currentTimeMillis()
    val days = daysSince(savedAt, nowMs / 1000, TimeZone.getDefault().getOffset(nowMs) / 1000).coerceAtLeast(0)
    return when (days) {
        0 -> stringResource(R.string.player_resume_today, at)
        1 -> stringResource(R.string.player_resume_yesterday, at)
        else -> pluralStringResource(R.plurals.player_resume_days_ago, days, at, days)
    }
}

/** One line of what's happening: ticked when [done], or a still ring while it waits. Nothing spins, as on the splash. */
@Composable
private fun Step(
    done: Boolean,
    text: String,
) {
    val colors = NeoTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (done) {
            Box(Modifier.size(StepMark).background(colors.done, CircleShape), contentAlignment = Alignment.Center) {
                Icon(NeoIcons.Tick, contentDescription = null, tint = colors.ink, modifier = Modifier.size(12.dp))
            }
        } else {
            val ring = colors.paper
            Canvas(Modifier.size(StepMark).padding(2.dp)) {
                drawArc(ring, startAngle = 0f, sweepAngle = 270f, useCenter = false, style = Stroke(width = 2.5.dp.toPx()))
            }
        }
        Text(text, style = NeoTheme.typography.body, color = colors.paper)
    }
}

@Composable
private fun BoxScope.Stopped(
    server: PlayServer,
    phase: PlayerPhase.Stopped,
    request: PlayRequest,
    actions: PlayerActions,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    val title = request.show.card.displayTitle()
    val why = failReasonText(phase.reason, title)
    val next = phase.next
    Column(
        Modifier
            .align(Alignment.Center)
            .width(StoppedWidth)
            .background(colors.ink.copy(alpha = STOPPED_FILL), RoundedCornerShape(StoppedRadius))
            .padding(StoppedPadding)
            .testTag(PLAYER_STOPPED_TAG),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(NeoIcons.Warning, contentDescription = null, tint = colors.warning, modifier = Modifier.size(28.dp))
        Text(
            when (phase.reason) {
                FailReason.Offline -> stringResource(R.string.home_offline_title)
                FailReason.OutOfMemory -> stringResource(R.string.player_stopped_memory_title)
                else -> stringResource(R.string.player_stopped_title, server.server.name)
            },
            style = typography.titleLarge.copy(fontSize = 24.sp, lineHeight = 30.sp),
            color = colors.paper,
        )
        Text(
            phase.atMs?.let {
                stringResource(
                    R.string.player_stopped_at,
                    why,
                    stringResource(R.string.streams_episode, request.episode),
                    formatPlaybackTime(it),
                )
            }
                ?: stringResource(R.string.player_stopped_why, why),
            style = typography.body.copy(lineHeight = 22.sp),
            color = colors.paper.copy(alpha = BODY_ALPHA),
        )
        // A fresh link from the same server usually works, so an expired one offers that first. So does running out of
        // memory, which the server didn't cause.
        val again = phase.reason == FailReason.LinkExpired || phase.reason == FailReason.OutOfMemory
        val tryAgain: @Composable () -> Unit = {
            NeoDialogButton(
                stringResource(R.string.player_try_again, server.server.name),
                actions.onTryAgain,
                (if (again) Modifier.focusRequester(first) else Modifier).testTag(PLAYER_TRY_AGAIN_TAG),
            )
        }
        NeoDialogButtons(Modifier.padding(top = 8.dp)) {
            if (again) tryAgain()
            if (next != null) {
                NeoDialogButton(
                    stringResource(R.string.player_try_server, serverName(next, server)),
                    actions.onTryNext,
                    (if (!again) Modifier.focusRequester(first) else Modifier).testTag(PLAYER_TRY_NEXT_TAG),
                )
            }
            NeoDialogButton(
                stringResource(R.string.player_choose_another),
                actions.onChooseAnother,
                (if (next == null && !again) Modifier.focusRequester(first) else Modifier).testTag(PLAYER_CHOOSE_TAG),
            )
            if (!again) tryAgain()
            ReportThisButton(ReportCategory.PLAYBACK, dialog = true)
        }
        val serverName = shownServerName(server.server.name, server.source.name)
        val code = phase.httpCode
        Text(
            when {
                serverName == null && code != null -> stringResource(R.string.player_footer_source_code, server.source.name, code)
                serverName == null -> server.source.name
                code != null -> stringResource(R.string.player_footer_code, server.source.name, serverName, code)
                else -> stringResource(R.string.player_footer, server.source.name, serverName)
            },
            style = typography.caption.copy(fontSize = 12.sp, lineHeight = 16.sp),
            color = colors.textFaint,
        )
    }
}

@Composable
internal fun episodeTitle(request: PlayRequest) =
    request.episodeTitle?.let { stringResource(R.string.streams_episode_titled, request.episode, it) }
        ?: stringResource(R.string.streams_episode, request.episode)

/** [server]'s name, with its edition when [other] has the same name, as a source's Sub and Dub servers can. */
@Composable
private fun serverName(
    server: PlayServer,
    other: PlayServer,
) = if (server.server.name == other.server.name) {
    stringResource(R.string.player_server_edition, server.server.name, editionName(server.server.edition))
} else {
    server.server.name
}
