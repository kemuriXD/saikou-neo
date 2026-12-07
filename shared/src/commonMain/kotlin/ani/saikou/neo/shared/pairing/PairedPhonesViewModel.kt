package ani.saikou.neo.shared.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.log.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val TAG = "PairedPhones"

/** A paired phone as Settings shows it: its name and when it paired. Its key stays in the store. */
public data class PairedPhoneRow(
    val id: String,
    val name: String,
    val pairedAtEpochSeconds: Long,
)

/** [phones] are null until the list is read, newest first. [asking] is the phone Remove is asking about. */
public data class PairedPhonesState(
    val phones: List<PairedPhoneRow>? = null,
    val asking: PairedPhoneRow? = null,
)

/**
 * Settings > Paired phones on the TV (ADR 0044): the phones that can reach it, and Remove, which asks first. A removed
 * phone leaves [phones], so the TV turns it away at its next connection until it pairs again.
 */
public class PairedPhonesViewModel(
    private val phones: PairedPhoneStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val shown = MutableStateFlow(PairedPhonesState())
    public val state: StateFlow<PairedPhonesState> = shown.asStateFlow()

    // Reads and removes run one at a time, so an older read never lands after a remove.
    private val turns = Mutex()

    init {
        refresh()
    }

    /** Reads the list again, as when Paired phones comes into view after a phone paired. */
    public fun refresh() {
        viewModelScope.launch {
            turns.withLock { show(read()) }
        }
    }

    /** Remove on [id]'s row: asks first. */
    public fun askToRemove(id: String) {
        shown.update { state -> state.phones?.firstOrNull { it.id == id }?.let { state.copy(asking = it) } ?: state }
    }

    /** Keep it: puts the question away. */
    public fun keep() {
        shown.update { it.copy(asking = null) }
    }

    /** Remove, once asked: forgets that phone, and only that one. */
    public fun remove() {
        val phone = shown.value.asking ?: return
        shown.update { it.copy(asking = null) }
        viewModelScope.launch {
            turns.withLock {
                val removed =
                    withContext(io) {
                        try {
                            phones.updatePhones { saved -> saved.filterNot { it.id == phone.id } }
                            true
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            AppLog.w(TAG, "Couldn't remove a paired phone", e)
                            false
                        }
                    }
                if (removed) show(read())
            }
        }
    }

    private suspend fun read(): List<PairedPhone> =
        withContext(io) {
            try {
                phones.readPhones()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Couldn't read the paired phones", e)
                emptyList()
            }
        }

    private fun show(saved: List<PairedPhone>) {
        val rows = saved.sortedByDescending { it.pairedAtEpochSeconds }.map { PairedPhoneRow(it.id, it.name, it.pairedAtEpochSeconds) }
        shown.update { state -> state.copy(phones = rows, asking = state.asking?.takeIf { it in rows }) }
    }
}
