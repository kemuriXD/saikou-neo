package ani.saikou.neo.shared.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Waiting for you on the phone's Home (#255): reports sent from Your TVs that can be finished here, newest first.
 * [refresh] collects what waits on the TVs first (ADR 0063). Dismiss takes one off the list without adding anything.
 * While the app is open, [startLooking] refreshes every [lookEveryMillis], which also keeps Your TVs' reach up to date
 * (#428). [store] blocks, so it's read on [io].
 */
public class ReportsFromTvsViewModel(
    private val store: ReportsFromTvsStore,
    private val collect: suspend () -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.Default,
    private val lookEveryMillis: Long = 30_000,
) : ViewModel() {
    private val shown = MutableStateFlow<List<ReportFromTv>>(emptyList())
    public val reports: StateFlow<List<ReportFromTv>> = shown.asStateFlow()

    init {
        reload()
    }

    private var refreshing: Job? = null

    /** Asks Your TVs for reports, then shows the list. Call it when the app comes to the front. Once at a time. */
    public fun refresh() {
        if (refreshing?.isActive == true) return
        refreshing =
            viewModelScope.launch {
                collect()
                read()
            }
    }

    private var looking: Job? = null

    /** [refresh] now and every [lookEveryMillis] until [stopLooking]. Call it when the app comes to the front. */
    public fun startLooking() {
        if (looking?.isActive == true) return
        looking =
            viewModelScope.launch {
                while (true) {
                    refresh()
                    delay(lookEveryMillis)
                }
            }
    }

    /** Stops looking again, such as when the app goes to the background. A look already under way finishes. */
    public fun stopLooking() {
        looking?.cancel()
        looking = null
    }

    /** Shows the list again, such as after a report was finished. */
    public fun reload() {
        viewModelScope.launch { read() }
    }

    public fun dismiss(code: String) {
        viewModelScope.launch {
            withContext(io) { store.remove(code) }
            read()
        }
    }

    private suspend fun read() {
        shown.value = withContext(io) { store.read() }.asReversed()
    }
}
