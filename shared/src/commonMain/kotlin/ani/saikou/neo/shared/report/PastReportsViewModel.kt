package ani.saikou.neo.shared.report

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A past report as the list shows it. */
public data class PastReportRow(
    val report: PastReport,
    val status: PastReportStatus,
)

/**
 * [rows] are null until the list is read. [open] is whether Past reports is on show, and [confirmingClear] whether it's
 * asking before clearing them all.
 */
public data class PastReportsState(
    val rows: List<PastReportRow>? = null,
    val open: Boolean = false,
    val confirmingClear: Boolean = false,
)

/**
 * Past reports (#558): the reports sent from this device, newest first, as Sent or Expired by [clock]. One can be
 * deleted, or all cleared after asking. Both only change the list on this device.
 */
public class PastReportsViewModel(
    private val past: PastReports,
    private val clock: () -> Long,
) : ViewModel() {
    private val shown = MutableStateFlow(PastReportsState())
    public val state: StateFlow<PastReportsState> = shown.asStateFlow()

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
        shown.update { it.copy(open = false, confirmingClear = false) }
    }

    public fun delete(code: String) {
        viewModelScope.launch { past.delete(code) }
    }

    /** Clear all: asks first, if there's anything to clear. */
    public fun askToClear() {
        shown.update { if (it.rows.isNullOrEmpty()) it else it.copy(confirmingClear = true) }
    }

    /** Clear all, once asked. */
    public fun clear() {
        if (!shown.value.confirmingClear) return
        shown.update { it.copy(confirmingClear = false) }
        viewModelScope.launch { past.clear() }
    }

    /** Keep them: puts the question away. */
    public fun keep() {
        shown.update { it.copy(confirmingClear = false) }
    }
}
