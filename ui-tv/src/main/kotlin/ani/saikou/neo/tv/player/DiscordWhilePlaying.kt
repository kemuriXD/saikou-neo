package ani.saikou.neo.tv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import ani.saikou.neo.shared.discord.status.DiscordNowPlaying
import ani.saikou.neo.shared.discord.status.DiscordWatching
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.shared.playback.PlayerPhase
import ani.saikou.neo.shared.playback.PlayerState
import ani.saikou.neo.tv.home.displayTitle
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

// How often a playing video is checked for a seek, which moves the status's timer.
private val CHECK_EVERY = 5.seconds

/**
 * Tells [nowPlaying] what's on screen, for the Discord status (#436): the episode while it starts or plays, and nothing
 * once it's paused, stopped, behind a dialog, left or the app goes to the background. Each change goes over at once;
 * the rest is [nowPlaying]'s, which only compares, so the video never waits.
 */
@Composable
internal fun DiscordWhilePlaying(
    nowPlaying: DiscordNowPlaying,
    state: PlayerState<*>,
    request: PlayRequest,
    playback: Playback,
) {
    val player = remember { Any() }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val phase = state.phase
    val starting = phase is PlayerPhase.Starting
    val watching = lifecycle.isAtLeast(Lifecycle.State.STARTED) && (starting || (phase is PlayerPhase.Playing && playback.playing))
    val card = request.show.card
    val title = card.displayTitle()
    LaunchedEffect(watching, starting, request.episode, request.episodeTitle, title) {
        if (!watching) return@LaunchedEffect nowPlaying.watching(player, null)
        while (true) {
            // Where it is isn't known until it plays.
            val known = !starting
            val watched =
                DiscordWatching(
                    title = title,
                    episode = request.episode,
                    episodes = card.episodes,
                    coverUrl = card.coverImageUrl,
                    aniListId = card.id,
                    positionMillis = playback.positionMs.takeIf { known },
                    durationMillis = playback.durationMs.takeIf { known && it > 0 },
                    episodeTitle = request.episodeTitle,
                )
            nowPlaying.watching(player, watched)
            delay(CHECK_EVERY)
        }
    }
    DisposableEffect(player) { onDispose { nowPlaying.watching(player, null) } }
}
