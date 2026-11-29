package ani.saikou.neo.shared.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What went wrong, as the user picks it. [id] is the category the report is stored under. */
public enum class ReportCategory(
    public val id: String,
) {
    PLAYBACK("playback"),
    MATCHING("matching"),
    SYNC("sync"),
    SOURCE("source"),
    DISPLAY("display"),
    OTHER("other"),
}

/** Why a report didn't send. Only [OFFLINE] can be tried again. */
public enum class NotSentReason { OFFLINE, DAILY_LIMIT, ONE_A_MINUTE }

/** Where Report a bug is. */
public sealed interface ReportStep {
    public data object Picking : ReportStep

    public data object Sending : ReportStep

    /** Stored as [code], which the user can quote. [phone] is what it offers for finishing it on a phone. */
    public data class Sent(
        val code: String,
        val phone: PhoneHandOff = PhoneHandOff.NoPhone,
    ) : ReportStep

    public data class NotSent(
        val reason: NotSentReason,
    ) : ReportStep
}

public data class ReportBugState(
    val picked: ReportCategory? = null,
    val step: ReportStep = ReportStep.Picking,
    val preview: ReportPreview? = null,
)

/**
 * Report a bug (#99): pick what went wrong, see what's included, then send. Nothing is sent until [send]. The TV can't
 * take a screenshot of the screen it was on, so a report from here goes without one. It carries [context], what the app
 * knew on the screen before Report a bug opened. A report that didn't reach the server can be sent again; one turned
 * down for a limit can't until later. Opened from an error (#559), it starts with the error's category [picked]. Once
 * sent, Add details on my phone hands the code to the paired [phones] (#560).
 */
public class ReportBugViewModel(
    private val context: Map<String, String>,
    preview: suspend () -> ReportPreview,
    picked: ReportCategory? = null,
    private val phones: PhoneHandOffs = NoPhones,
    private val send: suspend (category: String, context: Map<String, String>) -> SendResult,
) : ViewModel() {
    private val shown = MutableStateFlow(ReportBugState(picked = picked))

    // The sent report's secret, for the phones it's handed to (ADR 0065). Kept out of the state the screen shows.
    private var secret: String? = null
    public val state: StateFlow<ReportBugState> = shown.asStateFlow()

    init {
        viewModelScope.launch {
            val details = preview()
            shown.update { it.copy(preview = details) }
        }
    }

    public fun pick(category: ReportCategory) {
        shown.update { if (it.step == ReportStep.Picking) it.copy(picked = category) else it }
    }

    /** Send report, or Try again after the TV couldn't reach the internet. */
    public fun send() {
        val now = shown.value
        val category = now.picked ?: return
        if (now.step != ReportStep.Picking && now.step != ReportStep.NotSent(NotSentReason.OFFLINE)) return
        shown.update { it.copy(step = ReportStep.Sending) }
        viewModelScope.launch {
            val next =
                when (val result = send(category.id, context)) {
                    is SendResult.Sent -> {
                        secret = result.secret
                        ReportStep.Sent(result.code, phones.offerFor(result))
                    }

                    is SendResult.Wait -> {
                        ReportStep.NotSent(result.wait.reason())
                    }

                    SendResult.Failed, SendResult.Unavailable -> {
                        ReportStep.NotSent(NotSentReason.OFFLINE)
                    }
                }
            shown.update { it.copy(step = next) }
        }
    }

    /** Add details on my phone: keeps the sent code for the paired phones, or offers pairing if there are none now. */
    public fun addOnPhone() {
        val sent = shown.value.step as? ReportStep.Sent ?: return
        val secret = secret ?: return
        if (sent.phone != PhoneHandOff.Ready) return
        shown.update { it.copy(step = sent.copy(phone = PhoneHandOff.Handing)) }
        viewModelScope.launch {
            val next = sent.copy(phone = phones.handedOff(sent.code, secret))
            shown.update { if (it.step == sent.copy(phone = PhoneHandOff.Handing)) it.copy(step = next) else it }
        }
    }

    /** Done: back to the list with nothing picked. */
    public fun done() {
        secret = null
        shown.update { it.copy(picked = null, step = ReportStep.Picking) }
    }
}

private fun ReportWait.reason() =
    when (this) {
        ReportWait.DAY -> NotSentReason.DAILY_LIMIT
        ReportWait.MINUTE -> NotSentReason.ONE_A_MINUTE
    }
