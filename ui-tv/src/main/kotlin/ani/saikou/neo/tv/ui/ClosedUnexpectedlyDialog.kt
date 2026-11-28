package ani.saikou.neo.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import ani.saikou.neo.shared.report.ClosedPrompt
import ani.saikou.neo.tv.R
import ani.saikou.neo.tv.settings.Body
import ani.saikou.neo.tv.settings.PaneTitle
import ani.saikou.neo.tv.theme.NeoTheme
import kotlinx.coroutines.launch

const val CLOSED_UNEXPECTEDLY_TAG = "closed-unexpectedly"
const val CLOSED_UNEXPECTEDLY_FIRST_TAG = "closed-unexpectedly-first"

private val DialogWidth = 420.dp
private const val SCRIM_ALPHA = 0.55f

/**
 * Asks over whatever screen is showing whether to send a report after the app closed unexpectedly (#546). Send report
 * has focus; the screen under it can't take focus while it shows. After sending, it shows the code and Done. Adding
 * details on the phone comes with the TV's Report a bug (#99).
 */
@Composable
fun ClosedUnexpectedlyDialog(
    prompt: ClosedPrompt,
    onSend: () -> Unit,
    onClose: () -> Unit,
) {
    if (prompt == ClosedPrompt.Hidden) return
    BackHandler(onBack = onClose)
    val colors = NeoTheme.colors
    val first = remember { FocusRequester() }
    // Whether it has had focus yet, so it only takes focus back once it had it.
    val held = remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Each step starts on its first button: Send report, Done or Try again.
    val step = prompt::class
    LaunchedEffect(step) { first.requestFocus() }
    val title =
        stringResource(
            when (prompt) {
                is ClosedPrompt.Sent -> R.string.closed_unexpectedly_sent_title
                ClosedPrompt.NotSent -> R.string.closed_unexpectedly_not_sent_title
                else -> R.string.closed_unexpectedly_title
            },
        )
    Box(Modifier.fillMaxSize().background(colors.scrimPlayer.copy(alpha = SCRIM_ALPHA)).testTag(CLOSED_UNEXPECTEDLY_TAG)) {
        Column(
            Modifier
                .align(Alignment.Center)
                .width(DialogWidth)
                .background(colors.surface, RoundedCornerShape(20.dp))
                .padding(24.dp)
                .semantics { paneTitle = title }
                // A screen under it that takes focus as it loads, such as Home, gives it straight back.
                .onFocusChanged {
                    if (it.hasFocus) {
                        held.value = true
                    } else if (held.value) {
                        // Later, not inside the focus change, as the step's next button may not be in place yet.
                        scope.launch { runCatching { first.requestFocus() } }
                    }
                }.focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = PaneTitle, color = colors.paper)
            val body =
                when (prompt) {
                    is ClosedPrompt.Sent -> stringResource(R.string.closed_unexpectedly_sent_body, prompt.code)
                    ClosedPrompt.NotSent -> stringResource(R.string.closed_unexpectedly_not_sent_body)
                    else -> stringResource(R.string.closed_unexpectedly_body)
                }
            Text(body, style = Body, color = colors.textMuted)
            NeoDialogButtons(Modifier.padding(top = 6.dp)) {
                val firstButton = Modifier.focusRequester(first).testTag(CLOSED_UNEXPECTEDLY_FIRST_TAG)
                when (prompt) {
                    is ClosedPrompt.Sent -> {
                        NeoDialogButton(stringResource(R.string.closed_unexpectedly_done), onClick = onClose, modifier = firstButton)
                    }

                    ClosedPrompt.NotSent -> {
                        NeoDialogButton(stringResource(R.string.closed_unexpectedly_try_again), onClick = onSend, modifier = firstButton)
                        NeoDialogButton(stringResource(R.string.closed_unexpectedly_not_now), onClick = onClose)
                    }

                    else -> {
                        val sending = prompt == ClosedPrompt.Sending
                        NeoDialogButton(
                            stringResource(if (sending) R.string.closed_unexpectedly_sending else R.string.closed_unexpectedly_send),
                            onClick = onSend,
                            modifier = firstButton,
                        )
                        NeoDialogButton(stringResource(R.string.closed_unexpectedly_not_now), onClick = onClose)
                    }
                }
            }
        }
    }
}
