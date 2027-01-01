package ani.saikou.neo.shared.library

import ani.saikou.neo.shared.account.ListDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * One show's entry in the edit panel, which saves itself (ADR 0106): once the picks have been left alone for [rest], or
 * at once with [flush]. Changes go one after another, so an earlier one never lands on top of a later one. One that's
 * already on its way finishes even when [scope] ends.
 */
public class EntryEditor(
    entry: EditDraft,
    private val scope: CoroutineScope,
    /** The date here, for the dates Completed fills in and as the last day one can be set to. */
    public val today: () -> ListDate,
    private val rest: Duration = 1.seconds,
    private val save: suspend (EditDraft) -> Boolean,
    private val remove: suspend (LibraryShow) -> Boolean,
) {
    private val mutableDraft = MutableStateFlow(entry)

    /** The entry with everything picked so far. */
    public val draft: StateFlow<EditDraft> = mutableDraft.asStateFlow()

    private val mutableFailed = MutableStateFlow(false)

    /** The last save or remove didn't go through. What was picked is kept, and [retry] sends it again. */
    public val failed: StateFlow<Boolean> = mutableFailed.asStateFlow()

    private val lock = Mutex()
    private var waiting: Job? = null

    // What to do once the show is off the list, while it's being removed or removing it failed.
    private var removing: (() -> Unit)? = null
    private var removed = false

    public fun edit(change: EditDraft) {
        if (removed) return
        removing = null
        mutableDraft.value = change
        mutableFailed.value = false
        waiting?.cancel()
        waiting =
            scope.launch {
                delay(rest)
                flush()
            }
    }

    /** Sends what was picked now, as when the panel closes. */
    public fun flush() {
        waiting?.cancel()
        if (removing == null) send { saveChanges() }
    }

    /** Takes the show off the list, without sending what was picked just before, and then calls [onRemoved]. */
    public fun remove(onRemoved: () -> Unit) {
        // A second press while the first is on its way does nothing.
        if (removing != null && !failed.value) return
        waiting?.cancel()
        removing = onRemoved
        mutableFailed.value = false
        send {
            removed = remove(draft.value.show)
            if (removed) onRemoved() else mutableFailed.value = true
        }
    }

    public fun retry() {
        removing?.let(::remove) ?: flush()
    }

    private suspend fun saveChanges() {
        val sending = draft.value
        if (!sending.changed) return
        mutableDraft.value = sending.sent(today())
        mutableFailed.value = false
        if (save(sending)) return
        // The changes count as unsent again, along with anything picked meanwhile.
        mutableDraft.update { it.copy(show = sending.show) }
        mutableFailed.value = true
    }

    private fun send(what: suspend () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable) { lock.withLock { what() } } }
    }
}
