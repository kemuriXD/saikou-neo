package ani.saikou.neo.shared.pairing

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The phone's connections to one TV, taking turns. A TV keeps one connection per phone and closes the older one when
 * the same phone connects again, so a look for Your TVs that ran while a sign-in was on its way cut one of them off
 * (#703). Each connection to a TV runs in its turn, for the whole process; different TVs don't wait for each other.
 */
internal object TvTurns {
    private val turns = HashMap<String, Mutex>()

    /** Runs [block], which connects to the TV with [tvId] and closes the connection before it returns, in its turn. */
    suspend fun <T> take(
        tvId: String,
        block: suspend () -> T,
    ): T = synchronized(turns) { turns.getOrPut(tvId) { Mutex() } }.withLock { block() }
}
