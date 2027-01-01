package ani.saikou.neo.tv.details

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import ani.saikou.neo.extension.api.Server
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.NeoOptionRow
import ani.saikou.neo.tv.ui.NeoPanel
import ani.saikou.neo.tv.ui.PanelDim
import ani.saikou.neo.tv.ui.PanelHeading
import ani.saikou.neo.tv.ui.keepsArrowsIn

internal const val EPISODE_MENU_TAG = "episode-menu"
internal const val EPISODE_PLAY_TAG = "episode-play"
internal const val EPISODE_SERVER_TAG = "episode-server"
internal const val MARK_WATCHED_TAG = "mark-watched"
internal const val MARK_UNWATCHED_TAG = "mark-unwatched"
internal const val EPISODE_RESET_TAG = "episode-reset"
internal const val EPISODE_REPORT_TAG = "episode-report"

private val RowHeight = 50.dp

/** What an episode's menu can do. A row whose action is null is left out. */
internal class EpisodeMenuActions(
    val onPlay: () -> Unit,
    val onServers: () -> Unit,
    /** Gets whether the episode was marked watched. */
    val onMark: ((watched: Boolean) -> Unit)?,
    val onReset: (() -> Unit)?,
    val onReport: (() -> Unit)?,
)

/**
 * The side panel holding OK on an episode opens (ADR 0052), named by its [title] with [about] over it. An episode not
 * watched yet can be marked watched, with those before it unless it's the [next] one, and a [watched] one unwatched.
 * Back calls [onClose].
 */
@Composable
internal fun EpisodeMenu(
    title: String,
    about: String?,
    episode: Int,
    watched: Boolean,
    next: Boolean,
    actions: EpisodeMenuActions,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    // Holding OK opens the menu, and letting go of it mustn't pick the row it opens on. Only an OK pressed here counts.
    val pressedHere = remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (!event.isOk()) return@onPreviewKeyEvent false
            // The held key keeps repeating once the menu is open; a fresh press starts at 0.
            if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) pressedHere.value = true
            !pressedHere.value
        },
    ) {
        PanelDim()
        NeoPanel(Modifier.keepsArrowsIn().testTag(EPISODE_MENU_TAG)) {
            PanelHeading(title, eyebrow = about)
            Action(R.string.details_menu_play, NeoIcons.Play, actions.onPlay, Modifier.focusRequester(first).testTag(EPISODE_PLAY_TAG))
            Action(R.string.details_menu_server, NeoIcons.Server, actions.onServers, Modifier.testTag(EPISODE_SERVER_TAG))
            actions.onMark?.let { mark ->
                if (watched) {
                    Action(
                        R.string.details_mark_unwatched,
                        NeoIcons.Cross,
                        { mark(false) },
                        Modifier.testTag(MARK_UNWATCHED_TAG),
                        // AniList keeps one count, so the episodes after this one go too.
                        if (episode > 1) {
                            stringResource(R.string.details_mark_unwatched_help, episode - 1)
                        } else {
                            stringResource(R.string.details_mark_unwatched_help_none)
                        },
                    )
                } else {
                    Action(
                        if (next) R.string.details_mark_watched else R.string.details_mark_watched_to_here,
                        if (next) NeoIcons.Tick else NeoIcons.Passed,
                        { mark(true) },
                        Modifier.testTag(MARK_WATCHED_TAG),
                    )
                }
            }
            actions.onReset?.let { Action(R.string.details_menu_reset, NeoIcons.Undo, it, Modifier.testTag(EPISODE_RESET_TAG)) }
            actions.onReport?.let { Action(R.string.details_menu_report, NeoIcons.Report, it, Modifier.testTag(EPISODE_REPORT_TAG)) }
        }
    }
}

@Composable
private fun Action(
    @StringRes name: Int,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier,
    help: String? = null,
) = NeoOptionRow(stringResource(name), onClick, modifier, help, icon, minHeight = RowHeight)

private fun KeyEvent.isOk() = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

/** "Hold OK for more", under the episode shown beside the list. Profile says [after] in its place. */
@Composable
internal fun MarkHint(
    after: String,
    modifier: Modifier = Modifier,
) {
    val colors = NeoTheme.colors
    val caption = NeoTheme.typography.caption
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.details_mark_hint_hold), style = caption, color = colors.textTertiary)
        Text(
            stringResource(R.string.details_mark_hint_key),
            style = caption.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
            color = colors.textTertiary,
            modifier = Modifier.border(1.dp, colors.lineStrong, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
        )
        Text(after, style = caption, color = colors.textTertiary)
    }
}
