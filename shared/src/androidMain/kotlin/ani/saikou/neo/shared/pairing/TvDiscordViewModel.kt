package ani.saikou.neo.shared.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Discord in the TV's Settings > Connections (#437): shows what the TV keeps at once, then what Discord says about it, from
 * [read] and [check] on [DiscordOnThisTv]. [disconnect] ends it.
 */
public class TvDiscordViewModel(
    private val read: suspend () -> TvDiscord,
    private val check: suspend () -> TvDiscord,
    private val disconnect: suspend () -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val mutableState = MutableStateFlow<TvDiscord?>(null)

    /** Null until [refresh] reads it. */
    public val state: StateFlow<TvDiscord?> = mutableState.asStateFlow()

    private var reading: Job? = null

    /** Reads it and asks Discord, when Settings opens. Until then nothing's read, so the app doesn't call Discord at start. */
    public fun refresh() {
        val running = reading
        reading =
            viewModelScope.launch {
                running?.cancelAndJoin()
                mutableState.value = withContext(io) { read() }
                mutableState.value = withContext(io) { check() }
            }
    }

    /** Disconnect Discord, once the person said so. */
    public fun disconnect() {
        val running = reading
        reading =
            viewModelScope.launch {
                // A check from before would show the account again.
                running?.cancelAndJoin()
                withContext(io) { disconnect.invoke() }
                mutableState.value = TvDiscord.NotConnected(endedByDiscord = false)
            }
    }
}
