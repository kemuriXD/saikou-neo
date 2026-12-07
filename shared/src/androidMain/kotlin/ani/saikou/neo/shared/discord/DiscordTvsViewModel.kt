package ani.saikou.neo.shared.discord

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.pairing.CollectedFromTvs
import ani.saikou.neo.shared.pairing.DiscordGrantNotSentException
import ani.saikou.neo.shared.pairing.DiscordGrantResult
import ani.saikou.neo.shared.pairing.OutdatedSide
import ani.saikou.neo.shared.pairing.PairedTv
import ani.saikou.neo.shared.pairing.PairedTvStore
import ani.saikou.neo.shared.pairing.PairingException
import ani.saikou.neo.shared.pairing.PairingFormatException
import ani.saikou.neo.shared.pairing.TvForgotPhoneException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What the phone keeps for Discord on Your TVs: the sign-in waiting for the browser, and which TVs it connected. Never a TV's grant. */
public interface DiscordTvStore : DiscordAttemptStore {
    public fun readConnected(): Set<String>

    public fun saveConnected(tvIds: Set<String>)
}

/** One of Your TVs on Settings > Discord. [inReach] is null until the phone has looked for it. */
public data class DiscordTvRow(
    val tv: PairedTv,
    val connected: Boolean,
    val inReach: Boolean?,
)

/** Why the last connect or disconnect didn't work. */
public sealed interface DiscordTvProblem {
    /** The person chose not to let the app in. */
    public data object Cancelled : DiscordTvProblem

    /** Discord or the TV refused, or anything else went wrong. */
    public data object Failed : DiscordTvProblem

    /** 10.12: the TV wasn't reached, so it has nothing new. */
    public data class OutOfReach(
        val tvName: String,
    ) : DiscordTvProblem

    /** The TV removed this phone, or paired before the link, so they pair again first. */
    public data class PairAgain(
        val tvName: String,
    ) : DiscordTvProblem

    /** The TV speaks another pairing format, so the [outdated] side needs an update first (#611). */
    public data class WrongFormat(
        val tvName: String,
        val outdated: OutdatedSide,
    ) : DiscordTvProblem

    /** 10.13: Disconnect didn't reach the TV, so it still shows the status. */
    public data class CouldntDisconnect(
        val tvName: String,
    ) : DiscordTvProblem
}

/**
 * Settings > Discord's TVs. [busy] is the ID of the TV being connected or disconnected. [stillShowing] names the TVs
 * that Sign out of Discord couldn't reach (10.7).
 */
public data class DiscordTvsState(
    val tvs: List<DiscordTvRow> = emptyList(),
    val finding: Boolean = false,
    val busy: String? = null,
    val problem: DiscordTvProblem? = null,
    val stillShowing: List<String> = emptyList(),
)

/**
 * Connects Discord to Your TVs from the phone (ADR 0045). [connect] asks Discord for a fresh grant for one TV with
 * [request], which skips the consent screen; the browser comes back to the app, which passes the answer to [finish].
 * The grant goes to the TV with [send] and the phone forgets it. A grant no TV kept is ended with [revoke]. [disconnect]
 * asks a TV to end its own. [findTvs] reaches Your TVs. [onConnected] and [onDisconnected] tell the status settings which
 * TVs to keep up to date (#434).
 */
public class DiscordTvsViewModel(
    private val clientId: String,
    private val request: DiscordGrantRequest,
    private val store: DiscordTvStore,
    private val tvStore: PairedTvStore,
    private val findTvs: suspend () -> CollectedFromTvs,
    private val send: suspend (PairedTv, DiscordGrant) -> DiscordGrantResult,
    private val disconnect: suspend (PairedTv) -> Unit,
    private val revoke: suspend (DiscordGrant) -> Unit,
    private val onConnected: suspend (tvId: String) -> Unit = {},
    private val onDisconnected: suspend (tvId: String) -> Unit = {},
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val mutableState = MutableStateFlow(DiscordTvsState())
    public val state: StateFlow<DiscordTvsState> = mutableState.asStateFlow()

    private val browserUrls = Channel<String>(Channel.BUFFERED)

    /** Addresses to open in the browser, each once. */
    public val browser: Flow<String> = browserUrls.receiveAsFlow()

    private val connectedTvs = Channel<String>(Channel.BUFFERED)

    /** The name of each TV that has just been connected, once (10.4). */
    public val connected: Flow<String> = connectedTvs.receiveAsFlow()

    /** What Try again does. */
    private var retryLast: (() -> Unit)? = null

    private var finding: Job? = null

    /** By ID, the TVs reached the last time the phone looked. Null until it has looked. */
    private var reached: Set<String>? = null

    /** TVs that took a grant since the last look began, so a look that missed one while it was busy doesn't hide it. */
    private val reachedSince = mutableSetOf<String>()

    /** One change to the connected TVs at a time, and one browser answer. */
    private val changes = Mutex()

    /** Counts Sign outs, so a grant swapped before one is ended rather than sent after it. */
    private var signOuts = 0

    init {
        viewModelScope.launch { show() }
    }

    /** Reads Your TVs again and looks for which are in reach. Asking again while it's looking asks once. */
    public fun refresh() {
        if (finding?.isActive == true) return
        finding =
            viewModelScope.launch {
                mutableState.update { it.copy(finding = true) }
                reachedSince.clear()
                try {
                    reached = findTvs().reached
                    show()
                } finally {
                    mutableState.update { it.copy(finding = false) }
                }
            }
    }

    /** Picks a TV in reach: opens Discord for a grant for it. */
    public fun connect(tvId: String) {
        retryLast = { connect(tvId) }
        pendingTv = tvId
        if (clientId.isBlank()) {
            mutableState.update { it.copy(problem = DiscordTvProblem.Failed) }
            return
        }
        mutableState.update { it.copy(problem = null) }
        viewModelScope.launch { browserUrls.send(withContext(io) { request.start(tvId) }) }
    }

    /** Reads the browser's answer at [uri]. An answer to some other sign-in changes nothing. */
    public fun finish(uri: String) {
        viewModelScope.launch {
            val signOutsBefore = signOuts
            val outcome = request.finish(uri)
            if (outcome is DiscordGrantOutcome.Granted) {
                val tvId = outcome.tvId
                if (tvId == null) {
                    // Not one of ours: a TV's sign-in always names its TV.
                    end(outcome.grant)
                } else {
                    changes.withLock {
                        // Signed out since this answer came in: the person's last word was to disconnect.
                        if (signOuts != signOutsBefore) end(outcome.grant) else give(tvId, outcome.grant)
                    }
                }
                return@launch
            }
            val problem =
                when (outcome) {
                    is DiscordGrantOutcome.Answered -> {
                        when (outcome.callback) {
                            DiscordCallback.Unrelated -> return@launch
                            DiscordCallback.ConsentNeeded -> return@launch askWithConsent()
                            DiscordCallback.Declined -> DiscordTvProblem.Cancelled
                            else -> DiscordTvProblem.Failed
                        }
                    }

                    else -> {
                        DiscordTvProblem.Failed
                    }
                }
            mutableState.update { it.copy(problem = problem) }
        }
    }

    /** Disconnect on a connected TV, once the person said yes (10.5). */
    public fun disconnect(tvId: String) {
        retryLast = { disconnect(tvId) }
        mutableState.update { it.copy(problem = null) }
        viewModelScope.launch {
            changes.withLock {
                val tv = withContext(io) { tvStore.readTvs() }.firstOrNull { it.id == tvId } ?: return@withLock
                mutableState.update { it.copy(busy = tvId) }
                try {
                    if (reachOut { disconnect(tv) }) {
                        forget(setOf(tvId))
                    } else {
                        mutableState.update { it.copy(problem = DiscordTvProblem.CouldntDisconnect(tv.name)) }
                    }
                } finally {
                    mutableState.update { it.copy(busy = null) }
                }
                show()
            }
        }
    }

    /**
     * Sign out of Discord: disconnects every connected TV it can reach and forgets them all. The ones it couldn't reach
     * are named in [DiscordTvsState.stillShowing], for the person to disconnect on the TV.
     */
    public fun signOut() {
        mutableState.update { it.copy(problem = null) }
        viewModelScope.launch {
            withContext(NonCancellable) {
                changes.withLock {
                    signOuts++
                    // A TV's sign-in still waiting for the browser would connect it after this.
                    withContext(io) { store.clearAttempt() }
                    val ids = withContext(io) { store.readConnected() }
                    val tvs = withContext(io) { tvStore.readTvs() }.filter { it.id in ids }
                    val away = tvs.filterNot { tv -> reachOut { disconnect(tv) } }
                    forget(ids)
                    mutableState.update { it.copy(stillShowing = away.map(PairedTv::name)) }
                    show()
                }
            }
        }
    }

    /** Try again on a message. */
    public fun retry() {
        retryLast?.invoke()
    }

    public fun dismiss() {
        mutableState.update { it.copy(problem = null) }
    }

    public fun dismissStillShowing() {
        mutableState.update { it.copy(stillShowing = emptyList()) }
    }

    /** Discord wants to show its consent screen after all, such as after the app's scopes changed. */
    private suspend fun askWithConsent() {
        val tvId = pendingTv ?: return
        browserUrls.send(withContext(io) { request.start(tvId, skipConsent = false) })
    }

    /** The TV the last sign-in was for, kept for [askWithConsent]. */
    private var pendingTv: String? = null

    /** Sends [grant] to the TV with [tvId]. The phone keeps no copy. */
    private suspend fun give(
        tvId: String,
        grant: DiscordGrant,
    ) {
        val tv = withContext(io) { tvStore.readTvs() }.firstOrNull { it.id == tvId }
        if (tv == null) {
            end(grant)
            mutableState.update { it.copy(problem = DiscordTvProblem.Failed) }
            return
        }
        mutableState.update { it.copy(busy = tvId) }
        val problem =
            try {
                when (send(tv, grant)) {
                    is DiscordGrantResult.Saved -> {
                        withContext(io) { store.saveConnected(store.readConnected() + tvId) }
                        reachedSince += tvId
                        onConnected(tvId)
                        connectedTvs.send(tv.name)
                        null
                    }

                    DiscordGrantResult.Refused, DiscordGrantResult.Failed -> {
                        end(grant)
                        DiscordTvProblem.Failed
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: DiscordGrantNotSentException) {
                end(grant)
                notReached(tv, e.reason)
            } catch (_: PairingException) {
                // Sent, but no answer: the TV may have kept it, and ending it would take its status away. It's listed as
                // connected, so Disconnect and Sign out still reach it.
                withContext(io) { store.saveConnected(store.readConnected() + tvId) }
                DiscordTvProblem.OutOfReach(tv.name)
            } finally {
                mutableState.update { it.copy(busy = null) }
            }
        mutableState.update { it.copy(problem = problem) }
        show()
    }

    private fun notReached(
        tv: PairedTv,
        reason: Exception,
    ): DiscordTvProblem =
        when (reason) {
            is TvForgotPhoneException -> DiscordTvProblem.PairAgain(tv.name)
            is PairingFormatException -> DiscordTvProblem.WrongFormat(tv.name, reason.outdated)
            is PairingException -> DiscordTvProblem.OutOfReach(tv.name)
            else -> DiscordTvProblem.Failed
        }

    /** Runs [action] on a TV and says whether it worked. Only cancellation is passed on. */
    private suspend fun reachOut(action: suspend () -> Unit): Boolean =
        try {
            action()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }

    private suspend fun forget(tvIds: Set<String>) {
        withContext(io) { store.saveConnected(store.readConnected() - tvIds) }
        tvIds.forEach { onDisconnected(it) }
    }

    /** Ends a grant no TV kept, even if the screen closes meanwhile. */
    private suspend fun end(grant: DiscordGrant) {
        withContext(NonCancellable) { revoke(grant) }
    }

    private fun inReach(
        tvId: String,
        reach: Set<String>?,
    ): Boolean? = if (tvId in reachedSince) true else reach?.let { tvId in it }

    private suspend fun show() {
        val (tvs, ids) = withContext(io) { tvStore.readTvs() to store.readConnected() }
        val reach = reached
        mutableState.update { state ->
            state.copy(
                tvs = tvs.map { tv -> DiscordTvRow(tv, tv.id in ids, if (tv.needsPairing) null else inReach(tv.id, reach)) },
            )
        }
    }
}
