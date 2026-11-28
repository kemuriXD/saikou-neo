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
    AlertDialog(
        onDismissRequest = onClose,
        modifier = Modifier.testTag(CLOSED_UNEXPECTEDLY_TAG),
        icon = { Icon(painterResource(R.drawable.icon_bug_report), contentDescription = null, Modifier.size(24.dp)) },
        title = {
            val title =
                when (prompt) {
                    is ClosedPrompt.Sent -> R.string.phone_closed_unexpectedly_sent_title
                    ClosedPrompt.NotSent -> R.string.phone_closed_unexpectedly_not_sent_title
                    else -> R.string.phone_closed_unexpectedly_title
                }
            Text(stringResource(title), textAlign = TextAlign.Center)
        },
        text = {
            Text(
                when (prompt) {
                    is ClosedPrompt.Sent -> stringResource(R.string.phone_closed_unexpectedly_sent_body, prompt.code)
                    ClosedPrompt.NotSent -> stringResource(R.string.phone_closed_unexpectedly_not_sent_body)
                    else -> stringResource(R.string.phone_closed_unexpectedly_body)
                },
            )
        },
        dismissButton = {
            if (prompt !is ClosedPrompt.Sent) {
                TextButton(onClick = onClose) { Text(stringResource(R.string.phone_closed_unexpectedly_not_now)) }
            }
        },
        confirmButton = {
            val (label, onClick) =
                when (prompt) {
                    is ClosedPrompt.Sent -> R.string.phone_closed_unexpectedly_done to onClose
                    ClosedPrompt.NotSent -> R.string.phone_closed_unexpectedly_try_again to onSend
                    ClosedPrompt.Sending -> R.string.phone_closed_unexpectedly_sending to onSend
                    else -> R.string.phone_closed_unexpectedly_send to onSend
                }
            TextButton(
                onClick = onClick,
                enabled = !sending,
                colors = ButtonDefaults.textButtonColors(contentColor = PhoneColors.pink),
            ) {
                Text(stringResource(label))
            }
        },
        containerColor = PhoneColors.surfaceRaised,
    )
}
