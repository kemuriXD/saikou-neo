package ani.saikou.neo.tv.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.extension.api.Server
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
import ani.saikou.neo.shared.playback.formatPlaybackTime
import ani.saikou.neo.shared.playback.shownServerName
import ani.saikou.neo.shared.playback.upNextAtMs
import ani.saikou.neo.shared.report.ReportCategory
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.details.editionName
import ani.saikou.neo.tv.details.failReasonText
import ani.saikou.neo.tv.home.displayTitle
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoDialog
import ani.saikou.neo.tv.ui.NeoDialogButtons
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NoticeActions
import ani.saikou.neo.tv.ui.ReportThisButton
import kotlinx.coroutines.delay
import java.util.TimeZone

internal const val PLAYER_STARTING_TAG = "player-starting"
internal const val PLAYER_STOPPED_TAG = "player-stopped"
internal const val PLAYER_BACK_TO_SHOW_TAG = "player-back-to-show"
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
    // To the show itself, when no other server is left to try.
    val onBackToShow: () -> Unit = {},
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
private val StartingTitle = DpSize(390.dp, 76.dp)
private val StartingWidth = 600.dp
private val StartingBarWidth = 220.dp
private val StartingBarHeight = 4.dp
private val StoppedWidth = 620.dp
private const val PICTURE_SCRIM = 0.55f
private const val BAR_TRACK_ALPHA = 0.25f
private const val ASKING_PROGRESS = 0.4f
private const val ANSWERED_PROGRESS = 0.8f
private const val UP_NEXT_CHECK_MS = 500L
private const val SKIP_CHECK_MS = 500L

/**
 * The player for [request]: the video full screen, with the show's picture and what's happening while it starts,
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
        // Still watching asks over the whole video, as nothing counts down.
        val shrinks = upNext != null && next != null && upNext.stillWatching == null
        if (shrinks) UpNextPicture(request, next)
        // One place for the video, so shrinking it for Up next keeps the same player view.
        Box(
            if (!shrinks) {
                Modifier.fillMaxSize()
            } else {
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = UpNextVideoRight, top = UpNextVideoTop)
                    .size(UpNextVideoWidth, UpNextVideoHeight)
                    .clip(RoundedCornerShape(UpNextVideoRadius))
            },
        ) {
            video(subtitlesAbove.takeIf { state.phase is PlayerPhase.Playing && upNext == null })
        }
        when (val phase = state.phase) {
            is PlayerPhase.Resume -> {
                PlayerPicture(request.art)
                Resume(phase, request, actions)
            }

            is PlayerPhase.Starting -> {
                if (!phase.quiet) {
                    PlayerPicture(request.art, SolidColor(scrim.copy(alpha = PICTURE_SCRIM)))
                    Starting(state, phase, request)
                }
            }

            is PlayerPhase.Stopped -> {
                PlayerPicture(request.art)
                Stopped(state.server, phase, request, actions)
            }

            is PlayerPhase.Playing -> {
                if (upNext != null && next != null) {
                    LaunchedEffect(Unit) { controls.hide() }
                    UpNextScreen(
                        next,
                        upNext,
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

/** The show's logo, the episode and how far starting has got: asking the server, then loading its video. */
@Composable
private fun BoxScope.Starting(
    state: PlayerState<Stream>,
    phase: PlayerPhase.Starting<Stream>,
    request: PlayRequest,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    // Nothing here to press. Focus stays on the screen for the remote's keys, and Back leaves for another server.
    val self = remember { FocusRequester() }
    LaunchedEffect(Unit) { self.requestFocus() }
    val answered = phase.answered != null
    Column(
        Modifier
            .align(Alignment.Center)
            .width(StartingWidth)
            .focusRequester(self)
            .focusable()
            .testTag(PLAYER_STARTING_TAG),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PlayerTitle(request, StartingTitle, typography.display, TextAlign.Center)
        Text(
            episodeTitle(request),
            style = typography.bodyLarge,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val progress by animateFloatAsState(if (answered) ANSWERED_PROGRESS else ASKING_PROGRESS, label = "starting")
        Box(
            Modifier
                .size(StartingBarWidth, StartingBarHeight)
                .clip(CircleShape)
                .background(colors.textPrimary.copy(alpha = BAR_TRACK_ALPHA)),
        ) { Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(colors.accentFill, CircleShape)) }
        val name = state.server.server.name
        Text(
            when {
                answered -> stringResource(R.string.player_buffering)
                state.failed.isNotEmpty() -> stringResource(R.string.player_trying_instead, name)
                else -> stringResource(R.string.player_asking, name)
            },
            style = typography.caption,
            color = colors.textTertiary,
        )
        // Where it stopped, as the resume question and the stop notice say, and a resume that rewinds says so (#768).
        if (state.stoppedAtMs > 0) {
            Text(
                stringResource(
                    if (state.rewound) R.string.player_starts_before else R.string.player_starts_at,
                    formatPlaybackTime(state.stoppedAtMs),
                ),
                style = typography.caption,
                color = colors.textTertiary,
                modifier = Modifier.testTag(PLAYER_STARTS_AT_TAG),
            )
        }
    }
}

/** Asks whether to carry on from where this TV stopped or start over. Resume has focus. */
@Composable
private fun BoxScope.Resume(
    phase: PlayerPhase.Resume,
    request: PlayRequest,
    actions: PlayerActions,
) {
    val resume = remember { FocusRequester() }
    LaunchedEffect(Unit) { resume.requestFocus() }
    NeoDialog(
        title = stringResource(R.string.player_resume_title, formatPlaybackTime(phase.atMs)),
        modifier = Modifier.testTag(PLAYER_RESUME_TAG),
        body = stoppedWhen(request.episode, request.progress?.savedAt),
        icon = NeoIcons.Play,
    ) {
        NeoDialogButtons(Modifier.padding(top = 10.dp)) {
            NeoButton(
                stringResource(R.string.player_resume),
                actions.onResume,
                Modifier.focusRequester(resume).testTag(PLAYER_RESUME_FROM_TAG),
                NeoIcons.Play,
            )
            NeoButton(
                stringResource(R.string.player_start_over),
                actions.onStartOver,
                Modifier.testTag(PLAYER_START_OVER_TAG),
                NeoIcons.Reset,
            )
        }
    }
}

/** "You stopped partway through episode 7 yesterday", or without the day when the time it was saved isn't known. */
@Composable
private fun stoppedWhen(
    episode: Int,
    savedAt: Long?,
): String {
    savedAt ?: return stringResource(R.string.player_resume_stopped, episode)
    val nowMs = System.currentTimeMillis()
    val days = daysSince(savedAt, nowMs / 1000, TimeZone.getDefault().getOffset(nowMs) / 1000).coerceAtLeast(0)
    return when (days) {
        0 -> stringResource(R.string.player_resume_today, episode)
        1 -> stringResource(R.string.player_resume_yesterday, episode)
        else -> pluralStringResource(R.plurals.player_resume_days_ago, days, episode, days)
    }
}

@Composable
private fun BoxScope.Stopped(
    server: PlayServer,
    phase: PlayerPhase.Stopped,
    request: PlayRequest,
    actions: PlayerActions,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    val next = phase.next
    val reason = failReasonText(phase.reason, request.show.card.displayTitle())
    val why = if (next == null && phase.reason != FailReason.Offline) stringResource(R.string.player_no_other_server, reason) else reason
    NeoDialog(
        title =
            if (phase.reason == FailReason.Offline) {
                stringResource(R.string.home_offline_title)
            } else {
                stringResource(R.string.player_stopped_title)
            },
        modifier = Modifier.testTag(PLAYER_STOPPED_TAG),
        body =
            phase.atMs?.let { stringResource(R.string.player_stopped_at, why, formatPlaybackTime(it)) }
                ?: stringResource(R.string.player_stopped_why, why),
        icon = NeoIcons.Warning,
        iconTint = NeoTheme.colors.warning,
        width = StoppedWidth,
    ) {
        // A fresh link from the same server usually works, so an expired one offers that first. Offline, no other server
        // can answer either.
        val again = phase.reason == FailReason.LinkExpired || phase.reason == FailReason.Offline
        val tryAgain: @Composable () -> Unit = {
            NeoButton(
                stringResource(R.string.player_try_again),
                actions.onTryAgain,
                (if (again || next == null) Modifier.focusRequester(first) else Modifier).testTag(PLAYER_TRY_AGAIN_TAG),
                NeoIcons.Reset,
            )
        }
        NeoDialogButtons(Modifier.padding(top = 10.dp)) {
            if (again) tryAgain()
            if (next != null) {
                NeoButton(
                    stringResource(R.string.player_try_server, serverName(next, server)),
                    actions.onTryNext,
                    (if (!again) Modifier.focusRequester(first) else Modifier).testTag(PLAYER_TRY_NEXT_TAG),
                    NeoIcons.Play,
                )
            }
            if (!again) tryAgain()
            if (next != null) {
                NeoButton(
                    stringResource(R.string.player_choose_another),
                    actions.onChooseAnother,
                    Modifier.testTag(PLAYER_CHOOSE_TAG),
                    NeoIcons.Server,
                )
            } else {
                NeoButton(
                    stringResource(R.string.player_back_to_show),
                    actions.onBackToShow,
                    Modifier.testTag(PLAYER_BACK_TO_SHOW_TAG),
                    NeoIcons.Back,
                )
            }
            ReportThisButton(ReportCategory.PLAYBACK)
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
            style = NeoTheme.typography.caption,
            color = NeoTheme.colors.textTertiary,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
internal fun episodeTitle(request: PlayRequest) =
    stringResource(R.string.details_episode_number, request.episode).let { number ->
        request.episodeTitle?.let { "$number · $it" } ?: number
    }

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
