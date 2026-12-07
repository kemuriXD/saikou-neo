package ani.saikou.neo.shared.discord.status

import ani.saikou.neo.shared.log.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okio.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Where the Discord status stands. */
public enum class DiscordStatusState {
    /** Nothing shown. */
    Off,

    /** Discord took the last activity. */
    Showing,

    /** Discord refused the token and a refresh couldn't fix it, or there's no token. The TV needs connecting again. */
    Disconnected,
}

/**
 * Shows, keeps up and clears this TV's Discord status with the headless sessions endpoint (ADR 0045), adapted from
 * Dartotsu's linked status with its owners' permission.
 *
 * The status follows the screen. Only the newest state is ever sent: a state that's replaced while an earlier one is on
 * its way is dropped, and a new state ends any wait for a resend or a retry at once. [clear] doesn't wait at all: it
 * deletes the session straight away, even mid-request, and a session that a request still on its way starts is deleted
 * as soon as it comes back. A shown status is resent every 9 minutes to keep it alive.
 *
 * Every [show] is sent, so callers show a new activity only when what's on screen changes, not on each tick.
 */
public class DiscordStatus(
    private val api: DiscordStatusApi,
    private val access: DiscordAccess,
    private val store: DiscordSessionStore,
    private val scope: CoroutineScope,
    // The store reads the Keystore and writes a file.
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private sealed interface Wanted {
        data class Show(
            val activity: DiscordActivity,
        ) : Wanted

        data object Clear : Wanted
    }

    // Each change gets a new serial, so the same activity asked for again still counts as newer.
    private data class Request(
        val serial: Long,
        val wanted: Wanted,
    )

    private enum class Outcome { Shown, Cleared, Failed, Disconnected, Replaced }

    private val wanted = MutableStateFlow(Request(0, Wanted.Clear))
    private val mutableState = MutableStateFlow(DiscordStatusState.Off)

    // The live session's token, and the store that remembers it, change only under the lock.
    private val lock = Mutex()
    private var session: String? = null

    // The token Disconnect cleared with, for a session a show on its way starts after it. The grant is gone by then.
    private var disconnected: String? = null

    public val state: StateFlow<DiscordStatusState> = mutableState

    /** Clears a session an earlier run left behind, then starts following [show] and [clear]. Call it once. */
    public fun start() {
        scope.launch {
            safely { withContext(io) { store.read() }?.let { end(it) } }
            run()
        }
    }

    public fun show(activity: DiscordActivity) {
        wanted.update { Request(it.serial + 1, Wanted.Show(activity)) }
    }

    public fun clear() {
        val serial = wanted.updateAndGet { Request(it.serial + 1, Wanted.Clear) }.serial
        mutableState.update { if (it == DiscordStatusState.Disconnected) it else DiscordStatusState.Off }
        // Straight away, unless a newer show came first: that one keeps the session.
        scope.launch { safely { endCurrent(serial) } }
    }

    /**
     * Clears the status with [accessToken], and returns once Discord has answered. Disconnect calls it after deleting the
     * grant the token came with, so the token still works until it's revoked next.
     */
    public suspend fun clearWith(accessToken: String) {
        val ending =
            lock.withLock {
                wanted.update { Request(it.serial + 1, Wanted.Clear) }
                disconnected = accessToken
                // A clear on its way may have taken the session without a token to delete it; the store still has it.
                session.also { session = null } ?: safely { withContext(io) { store.read() } }
            }
        mutableState.value = DiscordStatusState.Off
        ending ?: return
        safely {
            if (api.delete(accessToken, ending) is HeadlessResult.Done) forget(ending) else AppLog.w(TAG, "Couldn't clear the status")
        }
    }

    private suspend fun run() {
        while (true) {
            val request = wanted.value
            val outcome =
                safely {
                    when (val want = request.wanted) {
                        Wanted.Clear -> Outcome.Cleared.also { endCurrent(request.serial) }
                        is Wanted.Show -> publish(request.serial, want.activity)
                    }
                }
            val wait: Duration? =
                when (outcome) {
                    Outcome.Shown -> KEEP_ALIVE

                    // Something unexpected, such as a Keystore failing, is tried again later too.
                    Outcome.Failed, null -> RETRY

                    Outcome.Cleared, Outcome.Disconnected -> null

                    Outcome.Replaced -> continue
                }
            awaitChange(request.serial, wait)
        }
    }

    /** Waits until something newer than [serial] is wanted, or [wait] passes. True when something newer came. */
    private suspend fun awaitChange(
        serial: Long,
        wait: Duration?,
    ): Boolean {
        if (wait == null) {
            wanted.first { it.serial != serial }
            return true
        }
        return withTimeoutOrNull(wait) { wanted.first { it.serial != serial } } != null
    }

    private suspend fun publish(
        serial: Long,
        activity: DiscordActivity,
    ): Outcome {
        var token = access.accessToken() ?: return disconnected()
        lock.withLock { disconnected = null }
        var refreshed = false
        var waited = false
        while (true) {
            val current = lock.withLock { session }
            when (val result = api.show(token, activity, current)) {
                is HeadlessResult.Done -> {
                    val started = result.session ?: return Outcome.Failed
                    lock.withLock {
                        session = started
                        withContext(io) { store.write(started) }
                    }
                    // A clear or a newer state that came meanwhile is handled next; this one isn't what's wanted now.
                    if (wanted.value.serial == serial) mutableState.value = DiscordStatusState.Showing
                    return Outcome.Shown
                }

                HeadlessResult.Unauthorized -> {
                    if (refreshed) return disconnected()
                    refreshed = true
                    // As Dartotsu does, a new token starts a new session. The old one is deleted with the new token.
                    val dropped = lock.withLock { session.also { session = null } }
                    token = access.refresh() ?: return disconnected()
                    dropped?.let { scope.launch { safely { end(it) } } }
                }

                is HeadlessResult.Later -> {
                    if (waited) return Outcome.Failed
                    waited = true
                    val wait = result.retryAfterMillis.coerceIn(0, MAX_RETRY_AFTER.inWholeMilliseconds).milliseconds
                    if (awaitChange(serial, wait)) return Outcome.Replaced
                }

                HeadlessResult.Failed -> {
                    return Outcome.Failed
                }
            }
        }
    }

    private fun disconnected(): Outcome {
        // Once, not on every episode a TV without Discord plays.
        if (mutableState.getAndUpdate { DiscordStatusState.Disconnected } != DiscordStatusState.Disconnected) {
            AppLog.i(TAG, "No Discord token to show the status with")
        }
        return Outcome.Disconnected
    }

    /** Ends the live session, if [serial] is still the newest state. */
    private suspend fun endCurrent(serial: Long) {
        val ending = lock.withLock { if (wanted.value.serial == serial) session.also { session = null } else null } ?: return
        end(ending)
    }

    /** Runs [block], turning anything unexpected into null so the status keeps working. */
    private suspend fun <T> safely(block: suspend () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            failed()
        } catch (_: RuntimeException) {
            // Such as a Keystore that fails, which some do.
            failed()
        }

    private fun failed(): Nothing? {
        AppLog.w(TAG, "Status update failed")
        return null
    }

    /** Deletes [ending]. Only once Discord confirms is it forgotten, so a failed delete is tried again on the next start. */
    private suspend fun end(ending: String) {
        var token = access.accessToken() ?: lock.withLock { disconnected } ?: return
        var result = api.delete(token, ending)
        if (result == HeadlessResult.Unauthorized) {
            token = access.refresh() ?: return Unit.also { disconnected() }
            result = api.delete(token, ending)
        }
        if (result !is HeadlessResult.Done) {
            AppLog.w(TAG, "Couldn't clear the status")
            return
        }
        forget(ending)
    }

    // A newer session may have been kept meanwhile; that one stays.
    private suspend fun forget(ending: String) = lock.withLock { withContext(io) { if (store.read() == ending) store.write(null) } }

    private companion object {
        const val TAG = "DiscordStatus"
        val KEEP_ALIVE = 9.minutes
        val RETRY = 1.minutes
        val MAX_RETRY_AFTER = 15.seconds
    }
}
