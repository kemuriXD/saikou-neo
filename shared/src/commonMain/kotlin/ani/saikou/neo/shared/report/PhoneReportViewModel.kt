package ani.saikou.neo.shared.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.pairing.ReportFromTv
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A screenshot the user is adding. [thisScreen] is the one taken of the screen Report a bug was opened from. */
public class ReportScreenshot(
    public val id: Int,
    public val bytes: ByteArray,
    public val thisScreen: Boolean = false,
)

/** What goes when the user sends: a new report with its [category], or details for a TV report when that's null. */
public class PhoneReportDraft(
    public val category: String?,
    public val description: String,
    public val screenshots: List<ByteArray>,
)

/** Where the phone's Report a bug or Finish report is. */
public sealed interface PhoneReportStep {
    public data object Editing : PhoneReportStep

    public data object Sending : PhoneReportStep

    /** Stored as [code] with [screenshots] screenshots. [details] when they were added to a report from a TV. */
    public data class Sent(
        val code: String,
        val screenshots: Int,
        val details: Boolean = false,
    ) : PhoneReportStep

    public data class NotSent(
        val reason: NotSentReason,
    ) : PhoneReportStep
}

public data class PhoneReportState(
    val finishing: ReportFromTv? = null,
    val picked: ReportCategory? = null,
    val description: String = "",
    val screenshots: List<ReportScreenshot> = emptyList(),
    val preview: ReportPreview? = null,
    val step: PhoneReportStep = PhoneReportStep.Editing,
) {
    /** A new report needs what went wrong; finishing one from a TV needs something to add. */
    val canSend: Boolean
        get() =
            if (finishing == null) picked != null else description.isNotBlank() || screenshots.isNotEmpty()

    val canAddScreenshot: Boolean get() = editable && screenshots.size < BugReportLimits.SCREENSHOTS

    internal val editable: Boolean
        get() = step == PhoneReportStep.Editing || step is PhoneReportStep.NotSent
}

/**
 * The phone's Report a bug and Finish report (#255). A new report works as the TV's does (pick what went wrong, see
 * what's included, send), and also takes what happened and up to three screenshots, starting with [thisScreen], the
 * screen it was opened from. Finishing a report from a TV ([finishing]) adds what happened and screenshots to its code,
 * then [finished] takes it off the list. Nothing is sent until [send], and nothing changes once it's sent.
 */
public class PhoneReportViewModel(
    finishing: ReportFromTv?,
    thisScreen: ByteArray?,
    preview: suspend () -> ReportPreview,
    private val finished: suspend (code: String) -> Unit = {},
    private val send: suspend (PhoneReportDraft) -> SendResult,
) : ViewModel() {
    private var nextId = 0
    private val shown =
        MutableStateFlow(
            PhoneReportState(
                finishing = finishing,
                screenshots = listOfNotNull(thisScreen?.let { ReportScreenshot(nextId++, it, thisScreen = true) }),
            ),
        )
    public val state: StateFlow<PhoneReportState> = shown.asStateFlow()

    init {
        // Finishing a TV report sends nothing else, so there's nothing to preview.
        if (finishing == null) {
            viewModelScope.launch {
                val details = preview()
                shown.update { it.copy(preview = details) }
            }
        }
    }

    public fun pick(category: ReportCategory) {
        shown.update { if (it.editable) it.copy(picked = category) else it }
    }

    public fun describe(text: String) {
        shown.update { if (it.editable) it.copy(description = text.take(BugReportLimits.DESCRIPTION_CHARS)) else it }
    }

    /** Adds a screenshot the phone has already shrunk under [BugReportLimits.PHOTO_BYTES], if there's room. */
    public fun addScreenshot(bytes: ByteArray) {
        shown.update { if (it.canAddScreenshot) it.copy(screenshots = it.screenshots + ReportScreenshot(nextId++, bytes)) else it }
    }

    /** Adds a picture the user picked once [load] has read and shrunk it. One that can't be read is left out. */
    public fun addScreenshot(load: suspend () -> ByteArray?) {
        if (!shown.value.canAddScreenshot) return
        viewModelScope.launch { load()?.let(::addScreenshot) }
    }

    public fun removeScreenshot(id: Int) {
        shown.update { if (it.editable) it.copy(screenshots = it.screenshots.filterNot { shot -> shot.id == id }) else it }
    }

    /** Send report or Send details, or Try again after the phone couldn't reach the internet. */
    public fun send() {
        val now = shown.value
        if (!now.canSend) return
        if (now.step != PhoneReportStep.Editing && now.step != PhoneReportStep.NotSent(NotSentReason.OFFLINE)) return
        shown.update { it.copy(step = PhoneReportStep.Sending) }
        val draft =
            PhoneReportDraft(now.picked?.id?.takeIf { now.finishing == null }, now.description.trim(), now.screenshots.map { it.bytes })
        viewModelScope.launch {
            val next =
                when (val result = send(draft)) {
                    is SendResult.Sent -> {
                        if (now.finishing != null) finished(now.finishing.code)
                        PhoneReportStep.Sent(result.code, draft.screenshots.size, details = now.finishing != null)
                    }

                    is SendResult.Wait -> {
                        PhoneReportStep.NotSent(
                            if (result.wait == ReportWait.DAY) NotSentReason.DAILY_LIMIT else NotSentReason.ONE_A_MINUTE,
                        )
                    }

                    SendResult.Failed, SendResult.Unavailable -> {
                        PhoneReportStep.NotSent(NotSentReason.OFFLINE)
                    }
                }
            shown.update { it.copy(step = next) }
        }
    }

    /**
     * Open on GitHub once it's sent: a new issue holding what the user wrote, the build and device, and the code. A report
     * from a TV names the TV, because this phone's details aren't the TV's.
     */
    public fun gitHubLink(): String? {
        val now = shown.value
        val sent = now.step as? PhoneReportStep.Sent ?: return null
        val build = now.finishing?.let { "TV: ${it.tvName}" } ?: now.preview?.let { reportBuild(it.device) }.orEmpty()
        return if (now.finishing != null) {
            gitHubIssueUrl(sent.code, now.description, build, null, ReportDevice.TV)
        } else {
            gitHubIssueUrl(sent.code, now.description, build, now.picked, ReportDevice.PHONE)
        }
    }
}
