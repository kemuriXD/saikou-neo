package ani.saikou.neo.shared.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** What the "closed unexpectedly" prompt shows. */
public sealed interface ClosedPrompt {
    public data object Hidden : ClosedPrompt

    public data object Asking : ClosedPrompt

    public data object Sending : ClosedPrompt

    /** Stored as [code], which the user can quote. [phone] is what it offers for finishing it on a phone. */
    public data class Sent(
        val code: String,
        val phone: PhoneHandOff = PhoneHandOff.NoPhone,
    ) : ClosedPrompt

    /** Not sent. Send tries again. */
    public data object NotSent : ClosedPrompt
}

/**
 * Asks, over the first screen, whether to send a report after the app closed unexpectedly. Send sends it as a crash
 * with no category step; [send] adds the previous run's log. The description names the closed run's ID, which its
 * crash report carries, so the two can be matched. Not now, Done, Back or a sent report clears [closes], so it isn't
 * asked about again. Builds that [canSend] nothing never ask. Once sent, Add details on my phone hands the code to the
 * paired [phones] (#560).
 */
public class ClosedUnexpectedlyViewModel(
    private val closes: UnexpectedCloses,
    private val canSend: Boolean,
    private val phones: PhoneHandOffs = NoPhones,
    private val send: suspend (category: String, description: String) -> SendResult,
) : ViewModel() {
    private val shown = MutableStateFlow<ClosedPrompt>(ClosedPrompt.Hidden)

    // The sent report's secret, for the phones it's handed to (ADR 0065). Kept out of the state the prompt shows.
    private var secret: String? = null
    public val state: StateFlow<ClosedPrompt> = shown.asStateFlow()

    init {
        viewModelScope.launch {
            closes.pending.collect { close ->
                if (close != null && canSend && shown.value == ClosedPrompt.Hidden) shown.value = ClosedPrompt.Asking
            }
        }
    }

    /** Send report, or Try again. */
    public fun send() {
        val close = closes.pending.value ?: return
        val now = shown.value
        if (now != ClosedPrompt.Asking && now != ClosedPrompt.NotSent) return
        shown.value = ClosedPrompt.Sending
        viewModelScope.launch {
            val next =
                when (val result = send(CATEGORY, describe(close))) {
                    is SendResult.Sent -> {
                        closes.clear()
                        secret = result.secret
                        ClosedPrompt.Sent(result.code, phones.offerFor(result))
                    }

                    SendResult.Failed, is SendResult.Wait -> {
                        ClosedPrompt.NotSent
                    }

                    SendResult.Unavailable -> {
                        closes.clear()
                        ClosedPrompt.Hidden
                    }
                }
            // Closed while it was sending: the report still went, but nothing shows.
            if (shown.value == ClosedPrompt.Sending) shown.value = next
        }
    }

    /** Add details on my phone: keeps the sent code for the paired phones, or offers pairing if there are none now. */
    public fun addOnPhone() {
        val sent = shown.value as? ClosedPrompt.Sent ?: return
        val secret = secret ?: return
        if (sent.phone != PhoneHandOff.Ready) return
        val handing = sent.copy(phone = PhoneHandOff.Handing)
        shown.value = handing
        viewModelScope.launch {
            val next = sent.copy(phone = phones.handedOff(sent.code, secret))
            if (shown.value == handing) shown.value = next
        }
    }

    /** Not now, Done or Back. While sending, it only hides the prompt: the report carries on. */
    public fun close() {
        secret = null
        closes.clear()
        shown.value = ClosedPrompt.Hidden
    }

    private companion object {
        const val CATEGORY = "crash"
    }
}

/** For example "Closed unexpectedly: crash. Run R2D2X7KM." */
internal fun describe(close: UnexpectedClose): String {
    val run = close.run?.let { " Run $it." } ?: ""
    return when (close.kind) {
        CloseKind.Crash -> "Closed unexpectedly: crash.$run"
        CloseKind.Freeze -> "Closed unexpectedly: freeze.$run"
        CloseKind.Unknown -> "Closed unexpectedly: unknown reason.$run"
    }
}
