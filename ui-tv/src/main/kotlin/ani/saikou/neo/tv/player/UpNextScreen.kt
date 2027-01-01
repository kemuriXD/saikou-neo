package ani.saikou.neo.tv.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.account.ShownNotice
import ani.saikou.neo.shared.playback.PlayRequest
import ani.saikou.neo.shared.playback.UpNext
import ani.saikou.neo.shared.playback.UpNextEpisode
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.AniListNotice
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoButtonRow
import ani.saikou.neo.tv.ui.NeoDialog
import ani.saikou.neo.tv.ui.NeoDialogButtons
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NoticeActions

internal const val UP_NEXT_TAG = "player-up-next"
internal const val UP_NEXT_PLAY_TAG = "player-up-next-play"
internal const val UP_NEXT_CREDITS_TAG = "player-up-next-credits"
internal const val UP_NEXT_STOP_TAG = "player-up-next-stop"

// From the design: the video shrinks to 272 × 153 at the top right, over the next episode's picture.
internal val UpNextVideoRight = 48.dp
internal val UpNextVideoTop = 38.dp
internal val UpNextVideoWidth = 272.dp
internal val UpNextVideoHeight = 153.dp
internal val UpNextVideoRadius = 18.dp
private val UpNextLeft = 48.dp
private val UpNextBottom = 48.dp
private val UpNextWidth = 480.dp

/** The next episode's picture, under the shrunk video. */
@Composable
internal fun BoxScope.UpNextPicture(
    request: PlayRequest,
    next: UpNextEpisode,
) = PlayerPicture(next.still ?: request.art, *cornerScrims())

/**
 * Up next, over [UpNextPicture]: [next]'s number, title and synopsis, with Play now and Watch credits, and [upNext]'s
 * seconds counting down over them. Play has focus. After a run of episodes it asks if you're still watching instead, and
 * Stop here calls [onStop]. The AniList [notice] shows bottom right. It doesn't take focus: Down from the buttons
 * reaches its Undo.
 */
@Composable
internal fun BoxScope.UpNextScreen(
    next: UpNextEpisode,
    upNext: UpNext,
    onPlay: () -> Unit,
    onCredits: () -> Unit,
    onStop: () -> Unit = {},
    notice: ShownNotice? = null,
    noticeActions: NoticeActions = NoticeActions(),
) {
    val run = upNext.stillWatching
    val play = remember { FocusRequester() }
    val undo = remember { FocusRequester() }
    var undoFocused by remember { mutableStateOf(false) }
    val canUndo = notice?.canUndo == true
    LaunchedEffect(run == null) { play.requestFocus() }
    // Undo gone while it had focus, focus goes back to Play. Read as Undo goes, before it loses focus.
    val hadFocus = undoFocused
    LaunchedEffect(canUndo) {
        if (!canUndo && hadFocus) play.requestFocus()
    }
    val toUndo = Modifier.leadsDownTo(undo.takeIf { canUndo })
    if (run == null) {
        Next(next, upNext, play, undo.takeIf { canUndo }, onPlay, onCredits)
    } else {
        NeoDialog(
            title = stringResource(R.string.player_still_watching),
            modifier = Modifier.testTag(UP_NEXT_TAG),
            body = pluralStringResource(R.plurals.player_still_watching_run, run, run, next.number),
            icon = NeoIcons.Waiting,
        ) {
            NeoDialogButtons(Modifier.padding(top = 10.dp)) {
                NeoButton(
                    stringResource(R.string.player_keep_watching),
                    onPlay,
                    toUndo.focusRequester(play).testTag(UP_NEXT_PLAY_TAG),
                    NeoIcons.Play,
                )
                NeoButton(stringResource(R.string.player_stop), onStop, toUndo.testTag(UP_NEXT_STOP_TAG), NeoIcons.Stop)
            }
        }
    }
    if (notice != null) {
        val focused = { it: Boolean ->
            undoFocused = it
            noticeActions.onUndoFocused(it)
        }
        AniListNotice(
            notice,
            noticeActions.copy(onUndoFocused = focused),
            undo,
            Modifier.focusProperties { up = play },
            corner = Alignment.BottomEnd,
        )
    }
}

/** Down goes to the notice's [undo] while it has one. */
private fun Modifier.leadsDownTo(undo: FocusRequester?) = focusProperties { if (undo != null) down = undo }

@Composable
private fun BoxScope.Next(
    next: UpNextEpisode,
    upNext: UpNext,
    play: FocusRequester,
    undo: FocusRequester?,
    onPlay: () -> Unit,
    onCredits: () -> Unit,
) {
    val colors = NeoTheme.colors
    val typography = NeoTheme.typography
    Column(
        Modifier
            .align(Alignment.BottomStart)
            .padding(start = UpNextLeft, bottom = UpNextBottom)
            .width(UpNextWidth)
            .testTag(UP_NEXT_TAG),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            upNext.secondsLeft?.let { stringResource(R.string.player_up_next_in, it) } ?: stringResource(R.string.player_up_next),
            style = typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = colors.accentText,
        )
        val number = stringResource(R.string.details_episode_number, next.number)
        if (next.title != null) Text(number, style = typography.captionStrong, color = colors.textSecondary)
        Text(
            next.title ?: number,
            style = typography.display,
            color = colors.textPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        next.synopsis?.let {
            Text(it, style = typography.bodyLarge, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        NeoButtonRow(Modifier.padding(top = 10.dp)) {
            NeoButton(
                stringResource(R.string.player_play_now),
                onPlay,
                Modifier.leadsDownTo(undo).focusRequester(play).testTag(UP_NEXT_PLAY_TAG),
                NeoIcons.Play,
            )
            NeoButton(
                stringResource(R.string.player_watch_credits),
                onCredits,
                Modifier.leadsDownTo(undo).testTag(UP_NEXT_CREDITS_TAG),
                NeoIcons.Hidden,
            )
        }
    }
}
