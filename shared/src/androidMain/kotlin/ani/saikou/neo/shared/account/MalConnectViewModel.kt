package ani.saikou.neo.shared.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.pairing.CollectedFromTvs
import ani.saikou.neo.shared.pairing.MalGrantResult
import ani.saikou.neo.shared.pairing.OutdatedSide
import ani.saikou.neo.shared.pairing.PairedTv
import ani.saikou.neo.shared.pairing.PairedTvStore
import ani.saikou.neo.shared.pairing.PairingException
import ani.saikou.neo.shared.pairing.PairingFormatException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
import org.json.JSONException
import java.io.IOException
import java.security.GeneralSecurityException

/** A MyAnimeList sign-in started in the browser for the TV with [tvId]. */
public class MalConnectAttempt(
    public val attempt: MalSignInAttempt,
    public val tvId: String,
) {
    override fun toString(): String = "MalConnectAttempt([redacted], $tvId)"
}

/**
 * What the phone keeps for MyAnimeList (ADR 0082): the sign-in waiting for the browser, and the MyAnimeList user name
 * each TV was connected as, by TV ID. Never a token. Calls block, so make them off the main thread.
 */
public interface MalConnectStore {
    public fun readAttempt(): MalConnectAttempt?

    public fun saveAttempt(attempt: MalConnectAttempt)

    public fun clearAttempt()

    public fun readConnections(): Map<String, String>

    public fun saveConnections(connections: Map<String, String>)
}

/** One of Your TVs on Settings > MyAnimeList. [inReach] is null until the phone has looked for it. */
public data class MalTvRow(
    val tv: PairedTv,
    val connectedAs: String?,
    val inReach: Boolean?,
)

/** Why the last connect didn't work. Each one changed nothing. */
public sealed interface MalProblem {
    /** The person didn't allow the app on MyAnimeList. */
    public data object Cancelled : MalProblem

    /** The answer came back after the sign-in had run out. */
    public data object Expired : MalProblem

    /** MyAnimeList or the TV refused it, or anything else went wrong. */
    public data object Failed : MalProblem

    public data class OutOfReach(
        val tvName: String,
    ) : MalProblem

    /** The TV speaks another pairing format, so the [outdated] side needs an update first (#611). */
    public data class WrongFormat(
        val tvName: String,
        val outdated: OutdatedSide,
    ) : MalProblem

    /** The TV keeps MyAnimeList only while it's signed in to AniList. */
    public data class NotSignedIn(
        val tvName: String,
    ) : MalProblem
}

/** Settings > MyAnimeList and Connect to a TV. [connecting] names the TV while its sign-in is on the way. */
public data class MalConnectState(
    val tvs: List<MalTvRow> = emptyList(),
    val finding: Boolean = false,
    val connecting: String? = null,
    val problem: MalProblem? = null,
)

/**
 * Connects MyAnimeList to one of Your TVs from the phone (ADR 0082). [connect] opens MyAnimeList's sign-in in [browser];
 * the browser comes back to [redirectUri], which the app passes to [finish]. The code is swapped for tokens, the user is
 * read, and the sign-in goes to the TV with [send]. Then the tokens are dropped: only the user name is kept, per TV.
 * [findTvs] reaches Your TVs and gives, by ID, whether each TV it reached is signed in to AniList and has MyAnimeList.
 * A TV that says it no longer has MyAnimeList, such as after Remove MyAnimeList there, shows as not connected (#663).
 */
public class MalConnectViewModel(
    private val clientId: String,
    private val redirectUri: String,
    private val store: MalConnectStore,
    private val tvStore: PairedTvStore,
    private val findTvs: suspend () -> CollectedFromTvs,
    private val exchange: suspend (code: String, verifier: String) -> MalResult<MalToken>,
    private val profile: suspend (MalToken) -> MalResult<MalProfile>,
    private val send: suspend (PairedTv, MalProfile, MalToken) -> MalGrantResult,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = { System.currentTimeMillis() / 1_000 },
    private val newVerifier: () -> String = MalSignIn::newVerifier,
    private val newState: () -> String = MalSignIn::newState,
) : ViewModel() {
    private val mutableState = MutableStateFlow(MalConnectState())
    public val state: StateFlow<MalConnectState> = mutableState.asStateFlow()

    private val browserUrls = Channel<String>(Channel.BUFFERED)

    /** Addresses to open in the browser, each once. */
    public val browser: Flow<String> = browserUrls.receiveAsFlow()

    /** The TV the last connect was for, for Try again. */
    private var lastTvId: String? = null

    private var finding: Job? = null

    /** One browser answer at a time, so the same answer arriving twice is read once. */
    private val finishing = Mutex()

    /** By ID, the TVs reached the last time the phone looked and whether each is signed in. Null until it has looked. */
    private var reached: Map<String, Boolean>? = null

    /** TVs connected since the last look began, so a look that reached one before its sign-in landed doesn't forget it. */
    private val connectedSince = mutableSetOf<String>()

    /** One change to the saved names at a time, as each reads them and writes them back. */
    private val connectionWrites = Mutex()

    init {
        viewModelScope.launch { show() }
    }

    /** Reads Your TVs again and looks for which are in reach. Asking again while it's looking asks once. */
    public fun refresh() {
        if (finding?.isActive == true) return
        finding =
            viewModelScope.launch {
                mutableState.update { it.copy(finding = true) }
                connectedSince.clear()
                try {
                    val found = findTvs()
                    reached = found.signedIn
                    forgetLost(found.myAnimeList)
                    show()
                } finally {
                    mutableState.update { it.copy(finding = false) }
                }
            }
    }

    /** Connect on a TV in reach: opens MyAnimeList's sign-in for it. */
    public fun connect(tvId: String) {
        lastTvId = tvId
        if (clientId.isBlank()) {
            mutableState.update { it.copy(problem = MalProblem.Failed) }
            return
        }
        mutableState.update { it.copy(problem = null) }
        viewModelScope.launch {
            val attempt = MalSignInAttempt(newState(), newVerifier(), now())
            withContext(io) { store.saveAttempt(MalConnectAttempt(attempt, tvId)) }
            browserUrls.send(MalSignIn.authorizeUrl(clientId, redirectUri, attempt.verifier, attempt.state))
        }
    }

    /** Try again on a message: a new sign-in for the same TV. */
    public fun retry() {
        lastTvId?.let(::connect)
    }

    public fun dismiss() {
        mutableState.update { it.copy(problem = null) }
    }

    /** Reads the browser's answer at [uri]. An answer to some other sign-in changes nothing. */
    public fun finish(uri: String) {
        viewModelScope.launch { finishing.withLock { finishOne(uri) } }
    }

    private suspend fun finishOne(uri: String) {
        val pending = withContext(io) { store.readAttempt() }
        val answer = MalSignIn.parseCallback(uri, redirectUri, pending?.attempt, now())
        if (pending == null || answer == MalCallback.Unrelated) return
        // A code works once, so the same answer coming back again belongs to no sign-in.
        withContext(io) { store.clearAttempt() }
        lastTvId = pending.tvId
        val problem =
            when (answer) {
                is MalCallback.Code -> connectTv(pending.tvId, answer)
                MalCallback.Declined -> MalProblem.Cancelled
                MalCallback.Expired -> MalProblem.Expired
                MalCallback.Invalid, MalCallback.Unrelated -> MalProblem.Failed
            }
        mutableState.update { it.copy(problem = problem) }
    }

    /** Swaps [answer]'s code, reads the user and sends both to the TV. The tokens go no further than this. */
    private suspend fun connectTv(
        tvId: String,
        answer: MalCallback.Code,
    ): MalProblem? {
        val tv = withContext(io) { tvStore.readTvs() }.firstOrNull { it.id == tvId } ?: return MalProblem.Failed
        mutableState.update { it.copy(connecting = tv.name) }
        try {
            val token = (exchange(answer.code, answer.verifier) as? MalResult.Success)?.value ?: return MalProblem.Failed
            val user = (profile(token) as? MalResult.Success)?.value ?: return MalProblem.Failed
            return when (send(tv, user, token)) {
                MalGrantResult.SAVED -> {
                    // Before the save, so a look that ends meanwhile doesn't forget it.
                    connectedSince += tv.id
                    connectionWrites.withLock {
                        withContext(io) {
                            val kept = store.readConnections() + (tv.id to user.name)
                            store.saveConnections(kept)
                        }
                    }
                    show()
                    null
                }

                MalGrantResult.SIGNED_OUT -> {
                    MalProblem.NotSignedIn(tv.name)
                }

                MalGrantResult.REFUSED -> {
                    MalProblem.Failed
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: PairingFormatException) {
            return MalProblem.WrongFormat(tv.name, e.outdated)
        } catch (_: PairingException) {
            return MalProblem.OutOfReach(tv.name)
        } catch (_: GeneralSecurityException) {
            // Such as the Keystore failing to sign the handshake. Nothing was sent.
            return MalProblem.Failed
        } catch (_: IOException) {
            return MalProblem.Failed
        } catch (_: JSONException) {
            return MalProblem.Failed
        } catch (_: IllegalStateException) {
            return MalProblem.Failed
        } finally {
            mutableState.update { it.copy(connecting = null) }
        }
    }

    /** Forgets the name of each TV that said it no longer has MyAnimeList. */
    private suspend fun forgetLost(myAnimeList: Map<String, Boolean>) {
        val lost = myAnimeList.filterValues { !it }.keys - connectedSince
        if (lost.isEmpty()) return
        connectionWrites.withLock {
            withContext(io) {
                val kept = store.readConnections()
                if (kept.keys.any { it in lost }) store.saveConnections(kept - lost)
            }
        }
    }

    /** Shows Your TVs with who each is connected as, and whether each was in reach the last time the phone looked. */
    private suspend fun show() {
        val (tvs, connections) = withContext(io) { tvStore.readTvs() to store.readConnections() }
        val reach = reached
        val rows =
            tvs.map { saved ->
                val tv = reach?.get(saved.id)?.let { saved.copy(signedIn = it) } ?: saved
                MalTvRow(tv, connections[saved.id], reach?.let { saved.id in it })
            }
        mutableState.update { it.copy(tvs = rows) }
    }
}
