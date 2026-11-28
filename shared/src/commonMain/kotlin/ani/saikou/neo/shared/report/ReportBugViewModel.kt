package ani.saikou.neo.shared.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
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

/** The screen a report is about: an image of it, if one was taken, and what [ani.saikou.neo.shared.crash.CrashContext] knew. */
public class ScreenSnapshot(
    public val screenshot: ByteArray?,
    public val context: Map<String, String>,
)

/** Why a report didn't send. Only [OFFLINE] can be tried again. */
public enum class NotSentReason { OFFLINE, DAILY_LIMIT, ONE_A_MINUTE }

/** Where Report a bug is. */
public sealed interface ReportStep {
    public data object Picking : ReportStep

    public data object Sending : ReportStep

    /** Stored as [code], which the user can quote. */
    public data class Sent(
        val code: String,
    ) : ReportStep

    public data class NotSent(
        val reason: NotSentReason,
    ) : ReportStep
}

public data class ReportBugState(
    val picked: ReportCategory? = null,
    val step: ReportStep = ReportStep.Picking,
    val snapshot: ScreenSnapshot? = null,
    val preview: ReportPreview? = null,
)

/**
 * Report a bug (#99): pick what went wrong, see what's included, then send. Nothing is sent until [send]. The report
 * carries [snapshot], the screen before Report a bug opened, rather than Report a bug itself. A report that didn't
 * reach the server can be sent again; one turned down for a limit can't until later.
 */
public class ReportBugViewModel(
    snapshot: suspend () -> ScreenSnapshot,
    preview: suspend () -> ReportPreview,
    private val send: suspend (category: String, screenshot: ByteArray?, context: Map<String, String>) -> SendResult,
) : ViewModel() {
    private val shown = MutableStateFlow(ReportBugState())
    public val state: StateFlow<ReportBugState> = shown.asStateFlow()

    // A screen that can't be had, as when taking it ran out of memory or was cancelled, leaves the report without it.
    private val screen =
        viewModelScope.async {
            try {
                snapshot()
            } catch (e: Throwable) {
                ensureActive()
                ScreenSnapshot(null, emptyMap())
            }
        }

    init {
        viewModelScope.launch {
            val taken = screen.await()
            shown.update { it.copy(snapshot = taken) }
        }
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
            // Waits for the screen, so a report sent at once still carries it.
            val taken = screen.await()
            val next =
                when (val result = send(category.id, taken.screenshot, taken.context)) {
                    is SendResult.Sent -> ReportStep.Sent(result.code)
                    is SendResult.Wait -> ReportStep.NotSent(result.wait.reason())
                    SendResult.Failed, SendResult.Unavailable -> ReportStep.NotSent(NotSentReason.OFFLINE)
                }
            shown.update { it.copy(step = next) }
        }
    }

    /** Done: back to the list with nothing picked. */
    public fun done() {
        shown.update { it.copy(picked = null, step = ReportStep.Picking) }
    }
}

private fun ReportWait.reason() =
    when (this) {
        ReportWait.DAY -> NotSentReason.DAILY_LIMIT
        ReportWait.MINUTE -> NotSentReason.ONE_A_MINUTE
    }

private val SCREENSHOT_QUALITIES = listOf(80, 60, 40)

/**
 * A screenshot under [BugReportLimits.SCREENSHOT_BYTES]: [encode] makes it at each JPEG quality in turn, best first, and
 * the first that fits is kept. Null when none fits or it can't be made, so the report goes without one.
 */
public fun fitScreenshot(encode: (quality: Int) -> ByteArray?): ByteArray? {
    for (quality in SCREENSHOT_QUALITIES) {
        val image = encode(quality) ?: return null
        if (image.size <= BugReportLimits.SCREENSHOT_BYTES) return image
    }
    return null
}
