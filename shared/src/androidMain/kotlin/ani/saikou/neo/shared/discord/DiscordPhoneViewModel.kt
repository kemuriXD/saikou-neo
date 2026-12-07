package ani.saikou.neo.shared.discord

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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

/** Why the last Discord sign-in didn't work. Neither changed anything. */
public enum class DiscordProblem {
    /** The person chose not to let the app in (10.10). */
    Cancelled,

    /** Discord answered with an error, too late, or couldn't be reached (10.11). */
    Failed,
}

/**
 * Settings > Discord on the phone. [profile] is who the phone is signed in as, or null when it isn't. [finishing] is
 * true while the browser's answer is being swapped for a grant. The tokens never show here.
 */
public data class DiscordPhoneState(
    val loading: Boolean = true,
    val profile: DiscordProfile? = null,
    val finishing: Boolean = false,
    val problem: DiscordProblem? = null,
)

/**
 * Signs the phone in to Discord (ADR 0045). [connect] opens Discord's consent screen in [browser]; the browser comes
 * back to [redirectUri], which the app passes to [finish]. The code is swapped for a grant with [exchange], [profile]
 * reads who it belongs to, and both are kept in [store]. This is the phone's own grant: it never goes to a TV.
 * [signOut] forgets it, then ends it with Discord through [revoke].
 */
public class DiscordPhoneViewModel(
    private val clientId: String,
    private val redirectUri: String,
    private val store: DiscordPhoneStore,
    private val exchange: suspend (code: String, verifier: String) -> DiscordAuthResult<DiscordGrant>,
    private val profile: suspend (DiscordGrant) -> DiscordAuthResult<DiscordProfile>,
    private val revoke: suspend (DiscordGrant) -> Unit,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val now: () -> Long = { System.currentTimeMillis() / 1_000 },
    private val newVerifier: () -> String = DiscordSignIn::newVerifier,
    private val newState: () -> String = DiscordSignIn::newState,
) : ViewModel() {
    private val mutableState = MutableStateFlow(DiscordPhoneState())
    public val state: StateFlow<DiscordPhoneState> = mutableState.asStateFlow()

    private val browserUrls = Channel<String>(Channel.BUFFERED)

    /** Addresses to open in the browser, each once. */
    public val browser: Flow<String> = browserUrls.receiveAsFlow()

    /** One browser answer at a time, so the same answer arriving twice is read once. */
    private val finishing = Mutex()

    init {
        viewModelScope.launch {
            val account = withContext(io) { store.readAccount() }
            // An answer read meanwhile wins over what was saved before it.
            mutableState.update { it.copy(loading = false, profile = it.profile ?: account?.profile) }
        }
    }

    /** Connect Discord: opens Discord's sign-in in the browser. */
    public fun connect() {
        if (clientId.isBlank()) {
            mutableState.update { it.copy(problem = DiscordProblem.Failed) }
            return
        }
        mutableState.update { it.copy(problem = null) }
        viewModelScope.launch {
            val attempt = DiscordSignInAttempt(newState(), newVerifier(), now())
            withContext(io) { store.saveAttempt(attempt) }
            browserUrls.send(DiscordSignIn.authorizeUrl(clientId, redirectUri, attempt.verifier, attempt.state))
        }
    }

    /** Try again on a message. */
    public fun retry(): Unit = connect()

    public fun dismiss() {
        mutableState.update { it.copy(problem = null) }
    }

    /** Reads the browser's answer at [uri]. An answer to some other sign-in changes nothing. */
    public fun finish(uri: String) {
        viewModelScope.launch { finishing.withLock { finishOne(uri) } }
    }

    /** Sign out of Discord: forgets the account on the phone first, then ends the grant with Discord if it can. */
    public fun signOut() {
        viewModelScope.launch {
            val account =
                finishing.withLock {
                    withContext(io) { store.readAccount()?.also { store.clearAccount() } }.also {
                        mutableState.update { it.copy(profile = null, problem = null) }
                    }
                }
            account?.let { end(it.grant) }
        }
    }

    /** Ends [grant] with Discord, even if the screen closes meanwhile: the phone has already forgotten it. */
    private suspend fun end(grant: DiscordGrant) {
        withContext(NonCancellable) { revoke(grant) }
    }

    private suspend fun finishOne(uri: String) {
        val pending = withContext(io) { store.readAttempt() }
        val answer = DiscordSignIn.parseCallback(uri, redirectUri, pending, now())
        if (pending == null || answer == DiscordCallback.Unrelated) return
        // A code works once, so the sign-in is forgotten before it's swapped. The same answer again belongs to none.
        withContext(io) { store.clearAttempt() }
        val problem =
            when (answer) {
                is DiscordCallback.Code -> signIn(answer)
                DiscordCallback.Declined -> DiscordProblem.Cancelled
                else -> DiscordProblem.Failed
            }
        mutableState.update { it.copy(problem = problem) }
    }

    /** Swaps [answer]'s code for a grant and reads who it belongs to. A grant whose owner can't be read is ended. */
    private suspend fun signIn(answer: DiscordCallback.Code): DiscordProblem? {
        mutableState.update { it.copy(finishing = true) }
        try {
            val grant = (exchange(answer.code, answer.verifier) as? DiscordAuthResult.Success)?.value ?: return DiscordProblem.Failed
            val who = (profile(grant) as? DiscordAuthResult.Success)?.value
            val kept = who != null && withContext(io) { store.saveAccount(DiscordPhoneAccount(who, grant)) }
            if (!kept) {
                // Nobody could end a grant the phone doesn't keep, so it's ended now.
                end(grant)
                return DiscordProblem.Failed
            }
            mutableState.update { it.copy(profile = who) }
            return null
        } finally {
            mutableState.update { it.copy(finishing = false) }
        }
    }
}
