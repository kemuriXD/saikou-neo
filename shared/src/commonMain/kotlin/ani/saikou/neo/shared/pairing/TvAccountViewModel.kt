package ani.saikou.neo.shared.pairing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.account.AccountStore
import ani.saikou.neo.shared.account.AniListProfile
import ani.saikou.neo.shared.account.SignInCheck
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The AniList account this TV is signed in to, for Settings > Connections. Null while signed out. With it, the MyAnimeList
 * user the TV mirrors to (ADR 0082), read with [readMalUser] and forgotten with [removeMal]. It's read again each time
 * [malChanges] says the TV's MyAnimeList account changed, such as when a phone connects it while the screen is open.
 * [checkAniList] asks AniList whether the sign-in still works, each time Settings opens.
 */
public class TvAccountViewModel(
    private val store: AccountStore,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val readMalUser: suspend () -> String? = { null },
    private val removeMal: suspend () -> Unit = {},
    malChanges: Flow<Unit> = emptyFlow(),
    private val checkAniList: suspend () -> SignInCheck? = { null },
) : ViewModel() {
    private val mutableProfile = MutableStateFlow<AniListProfile?>(null)
    public val profile: StateFlow<AniListProfile?> = mutableProfile.asStateFlow()

    private val mutableRead = MutableStateFlow(false)

    /** True once the account has been read, so a null [profile] means nobody is signed in. */
    public val read: StateFlow<Boolean> = mutableRead.asStateFlow()

    private val mutableMalUser = MutableStateFlow<String?>(null)

    /** The MyAnimeList user name, or null when MyAnimeList isn't connected. */
    public val malUser: StateFlow<String?> = mutableMalUser.asStateFlow()

    private val mutableSignIn = MutableStateFlow<SignInCheck?>(null)

    /** How the AniList sign-in stands, or null until [check] has an answer. */
    public val signIn: StateFlow<SignInCheck?> = mutableSignIn.asStateFlow()

    private var reading: Job? = null
    private var checking: Job? = null

    /** Held while the MyAnimeList user is read or forgotten, so a read from before can't show it again after. */
    private val malTurns = Mutex()

    init {
        refresh()
        viewModelScope.launch { malChanges.collect { readMal() } }
    }

    /** Reads the account again, such as after Sign in or when Settings opens. */
    public fun refresh() {
        reading =
            viewModelScope.launch {
                mutableProfile.value = withContext(io) { store.readAccount() }?.profile
                mutableRead.value = true
                readMal()
            }
        // Someone signing in again settles what the last check found.
        if (mutableSignIn.value != null) check()
    }

    /** Asks AniList whether the sign-in still works, when Settings opens and for Try again. */
    public fun check() {
        val running = checking
        checking =
            viewModelScope.launch {
                running?.cancelAndJoin()
                mutableSignIn.value = withContext(io) { checkAniList() }
            }
    }

    private suspend fun readMal() {
        malTurns.withLock { mutableMalUser.value = withContext(io) { readMalUser() } }
    }

    /**
     * Sign out in Settings > Connections: forgets the account on this TV, and MyAnimeList with it. The phone and other TVs
     * stay signed in.
     */
    public fun signOut() {
        forget {
            store.clearAccount()
            // AniList first, so a MyAnimeList sign-in a phone sends now is refused.
            removeMal()
            mutableProfile.value = null
            mutableSignIn.value = null
        }
    }

    /** Remove MyAnimeList: this TV stops mirroring. AniList stays signed in. */
    public fun removeMal() {
        forget { removeMal.invoke() }
    }

    private fun forget(work: suspend () -> Unit) {
        val running = listOfNotNull(reading, checking)
        viewModelScope.launch {
            // A read from before would show the account again.
            running.forEach { it.cancelAndJoin() }
            malTurns.withLock {
                withContext(io) { work() }
                mutableMalUser.value = null
            }
        }
    }
}
