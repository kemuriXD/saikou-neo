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
import ani.saikou.neo.shared.report.PhoneHandOff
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
 * has focus; the screen under it can't take focus while it shows. After sending, it shows the code with Add details on
 * my phone, or Pair a phone with no paired phone, and Done (#560).
 */
@Composable
fun ClosedUnexpectedlyDialog(
    prompt: ClosedPrompt,
    onSend: () -> Unit,
    onClose: () -> Unit,
    onAddOnPhone: () -> Unit = {},
    onPairPhone: () -> Unit = {},
) {
    if (prompt == ClosedPrompt.Hidden) return
    BackHandler(onBack = onClose)
    val colors = NeoTheme.colors
    val first = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    // Each step starts on its first button: Send report, Add details on my phone, Pair a phone, Done or Try again.
    val phone = (prompt as? ClosedPrompt.Sent)?.phone
    val onPhone = phone as? PhoneHandOff.OnPhone
    LaunchedEffect(prompt::class, phone?.shown()) { first.requestFocus() }
    val title =
        stringResource(
            when (prompt) {
                is ClosedPrompt.Sent -> if (onPhone != null) R.string.report_on_phone_title else R.string.closed_unexpectedly_sent_title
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
                // Without focus, as when a screen under it takes focus as it loads, it takes focus back. Later, not
                // inside the focus change, as the step's next button may not be in place yet.
                .onFocusChanged { if (!it.hasFocus) scope.launch { val _ = runCatching { first.requestFocus() } } }
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = PaneTitle, color = colors.paper)
            val body =
                when (prompt) {
                    is ClosedPrompt.Sent -> {
                        when (phone) {
                            is PhoneHandOff.OnPhone -> onPhoneText(phone)
                            PhoneHandOff.NoPhone -> stringResource(R.string.closed_unexpectedly_sent_no_phone_body, prompt.code)
                            else -> stringResource(R.string.closed_unexpectedly_sent_body, prompt.code)
                        }
                    }

                    ClosedPrompt.NotSent -> {
                        stringResource(R.string.closed_unexpectedly_not_sent_body)
                    }

                    else -> {
                        stringResource(R.string.closed_unexpectedly_body)
                    }
                }
            Text(body, style = Body, color = colors.textMuted)
            NeoDialogButtons(Modifier.padding(top = 6.dp)) {
                val firstButton = Modifier.focusRequester(first).testTag(CLOSED_UNEXPECTEDLY_FIRST_TAG)
                when (prompt) {
                    is ClosedPrompt.Sent -> {
                        when (phone) {
                            is PhoneHandOff.OnPhone -> {
                                NeoDialogButton(
                                    stringResource(R.string.closed_unexpectedly_done),
                                    onClick = onClose,
                                    modifier = firstButton,
                                )
                            }

                            PhoneHandOff.NoPhone, null -> {
                                NeoDialogButton(stringResource(R.string.report_pair_phone), onClick = onPairPhone, modifier = firstButton)
                                NeoDialogButton(stringResource(R.string.closed_unexpectedly_done), onClick = onClose)
                            }

                            else -> {
                                NeoDialogButton(
                                    stringResource(R.string.report_add_on_phone),
                                    onClick = onAddOnPhone,
                                    modifier = firstButton,
                                )
                                NeoDialogButton(stringResource(R.string.closed_unexpectedly_done), onClick = onClose)
                            }
                        }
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
