package ani.saikou.neo.shared.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** A past report as the list shows it. */
public data class PastReportRow(
    val report: PastReport,
    val status: PastReportStatus,
)

/**
 * [rows] are null until the list is read. [open] is whether Past reports is on show, and [confirmingClear] whether it's
 * asking before clearing them all. [deleted] is the report just deleted, while Undo can still put it back.
 */
public data class PastReportsState(
    val rows: List<PastReportRow>? = null,
    val open: Boolean = false,
    val confirmingClear: Boolean = false,
    val deleted: PastReport? = null,
)

/**
 * Past reports (#558): the reports sent from this device, newest first, as Sent or Expired by [clock]. One can be
 * deleted, with Undo for [undoFor] as other removals have, or all cleared after asking. Both only change the list on this
 * device.
 */
public class PastReportsViewModel(
    private val past: PastReports,
    private val clock: () -> Long,
    private val undoFor: Duration = UNDO_FOR,
) : ViewModel() {
    private val shown = MutableStateFlow(PastReportsState())
    public val state: StateFlow<PastReportsState> = shown.asStateFlow()
    private var undoTimer: Job? = null

    init {
        viewModelScope.launch {
            past.reports.collect { reports ->
                val now = clock()
                val rows = reports.shown(now).map { PastReportRow(it, it.status(now)) }
                shown.update { it.copy(rows = rows, confirmingClear = it.confirmingClear && rows.isNotEmpty()) }
            }
        }
    }

    public fun open() {
        shown.update { it.copy(open = true) }
    }

    /** Back to Report a bug, putting away the question if it's asking. */
    public fun close() {
        undoTimer?.cancel()
        shown.update { it.copy(open = false, confirmingClear = false, deleted = null) }
    }

    /** Takes the report with [code] off the list, and offers Undo for a while. */
    public fun delete(code: String) {
        val report =
            shown.value.rows
                ?.firstOrNull { it.report.code == code }
                ?.report
        undoTimer?.cancel()
        shown.update { it.copy(deleted = report) }
        viewModelScope.launch { past.delete(code) }
        if (report == null) return
        undoTimer =
            viewModelScope.launch {
                delay(undoFor)
                shown.update { if (it.deleted == report) it.copy(deleted = null) else it }
            }
    }

    /** Puts back the report just deleted, while Undo shows. */
    public fun undo() {
        val report = shown.value.deleted ?: return
        undoTimer?.cancel()
        shown.update { it.copy(deleted = null) }
        viewModelScope.launch { past.add(report) }
    }

    /** Clear all: asks first, if there's anything to clear. */
    public fun askToClear() {
        shown.update { if (it.rows.isNullOrEmpty()) it else it.copy(confirmingClear = true) }
    }

    /** Clear all, once asked. */
    public fun clear() {
        if (!shown.value.confirmingClear) return
        undoTimer?.cancel()
        shown.update { it.copy(confirmingClear = false, deleted = null) }
        viewModelScope.launch { past.clear() }
    }

    /** Keep them: puts the question away. */
    public fun keep() {
        shown.update { it.copy(confirmingClear = false) }
    }
}

// As long as the AniList notice shows its Undo.
private val UNDO_FOR = 8.seconds
