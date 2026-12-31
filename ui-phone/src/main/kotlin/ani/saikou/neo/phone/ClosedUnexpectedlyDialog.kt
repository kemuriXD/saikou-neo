package ani.saikou.neo.phone

import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ani.saikou.neo.phone.theme.PhoneColors
import ani.saikou.neo.shared.report.ClosedPrompt

internal const val CLOSED_UNEXPECTEDLY_TAG = "closed-unexpectedly"

/**
 * 5.7: after the app closed unexpectedly, asks whether to send a report. Once sent it shows the code and Done; the
 * 5.3 page with Open on GitHub comes with the phone's Report a bug (#255). Not now while sending only hides it.
 */
@Composable
internal fun ClosedUnexpectedlyDialog(
    prompt: ClosedPrompt,
    onSend: () -> Unit,
    onClose: () -> Unit,
) {
    if (prompt == ClosedPrompt.Hidden) return
    val sending = prompt == ClosedPrompt.Sending
    val title =
        when (prompt) {
            is ClosedPrompt.Sent -> R.string.phone_closed_unexpectedly_sent_title
            ClosedPrompt.NotSent -> R.string.phone_closed_unexpectedly_not_sent_title
            else -> R.string.phone_closed_unexpectedly_title
        }
    val body =
        when (prompt) {
            is ClosedPrompt.Sent -> stringResource(R.string.phone_closed_unexpectedly_sent_body, prompt.code)
            ClosedPrompt.NotSent -> stringResource(R.string.phone_closed_unexpectedly_not_sent_body)
            else -> stringResource(R.string.phone_closed_unexpectedly_body)
        }
    PhoneSheet(onClose, Modifier.testTag(CLOSED_UNEXPECTEDLY_TAG)) { close ->
        SheetHeading(stringResource(title), body, R.drawable.icon_bug_report)
        SheetActions {
            if (prompt is ClosedPrompt.Sent) {
                PhoneButton(onClick = { close.then(onClose) }, modifier = WIDE) { ButtonLabel(R.string.phone_closed_unexpectedly_done) }
                return@SheetActions
            }
            val send =
                when (prompt) {
                    ClosedPrompt.NotSent -> R.string.phone_closed_unexpectedly_try_again
                    ClosedPrompt.Sending -> R.string.phone_closed_unexpectedly_sending
                    else -> R.string.phone_closed_unexpectedly_send
                }
            // The sheet stays, to say how sending went.
            PhoneButton(onClick = onSend, modifier = WIDE, enabled = !sending) { ButtonLabel(send) }
            PhoneButton(onClick = { close.then(onClose) }, modifier = WIDE, look = ButtonLook.Quiet) {
                ButtonLabel(R.string.phone_closed_unexpectedly_not_now)
            }
        }
    }
}
