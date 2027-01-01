package ani.saikou.neo.tv.player

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.theme.NeoTheme
import ani.saikou.neo.tv.ui.NeoButton
import ani.saikou.neo.tv.ui.NeoDialog
import ani.saikou.neo.tv.ui.NeoDialogButtons
import ani.saikou.neo.tv.ui.NeoIcons
import ani.saikou.neo.tv.ui.keepsArrowsIn

internal const val ASK_ANILIST_TAG = "player-ask-anilist"
internal const val ASK_ANILIST_UPDATE_TAG = "player-ask-anilist-update"
internal const val ASK_ANILIST_LATER_TAG = "player-ask-anilist-later"
internal const val ASK_ANILIST_NOT_TAG = "player-ask-anilist-not"

private val AskWidth = 560.dp

/**
 * "Keep your list up to date?" for [show], after [episode] counted, over the dimmed player (ADR 0053). Always has focus
 * first, and focus stays in the dialog. The answer is for this show. Ask each time sends nothing for now, as Back does,
 * which the player handles.
 */
@Composable
internal fun BoxScope.AskAniList(
    show: String,
    episode: Int,
    onAnswer: (update: Boolean?) -> Unit,
) {
    val always = remember { FocusRequester() }
    LaunchedEffect(Unit) { always.requestFocus() }
    NeoDialog(
        title = stringResource(R.string.player_ask_anilist_title),
        modifier = Modifier.keepsArrowsIn().testTag(ASK_ANILIST_TAG),
        body = stringResource(R.string.player_ask_anilist_body, episode, show),
        icon = NeoIcons.Episodes,
        width = AskWidth,
    ) {
        NeoDialogButtons(Modifier.padding(top = 10.dp)) {
            NeoButton(
                stringResource(R.string.player_ask_anilist_update),
                { onAnswer(true) },
                Modifier.focusRequester(always).testTag(ASK_ANILIST_UPDATE_TAG),
                NeoIcons.Tick,
            )
            NeoButton(stringResource(R.string.player_ask_anilist_later), { onAnswer(null) }, Modifier.testTag(ASK_ANILIST_LATER_TAG))
            NeoButton(stringResource(R.string.player_ask_anilist_not), { onAnswer(false) }, Modifier.testTag(ASK_ANILIST_NOT_TAG))
        }
        Text(
            stringResource(R.string.player_ask_anilist_note),
            style = NeoTheme.typography.caption,
            color = NeoTheme.colors.textTertiary,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}
