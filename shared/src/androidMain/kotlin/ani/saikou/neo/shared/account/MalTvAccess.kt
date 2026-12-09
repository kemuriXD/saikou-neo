package ani.saikou.neo.shared.account

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The MyAnimeList account a phone sent this TV (ADR 0082), for the AniList user who was signed in to the TV then. The
 * tokens never show in text.
 */
public class MalAccount(
    public val profile: MalProfile,
    public val token: MalToken,
    public val aniListUserId: Int,
) {
    override fun toString(): String = "MalAccount(${profile.name}, [redacted])"
}

/** Where the TV keeps its [MalAccount]. Reads and writes block, so call them off the main thread. */
public interface MalAccountStore {
    public fun readMalAccount(): MalAccount?

    /** Whether it was saved. A Keystore that can't seal it leaves nothing saved. */
    public fun saveMalAccount(account: MalAccount): Boolean

    public fun clearMalAccount()
}

/**
 * Held while the TV's MyAnimeList account is checked and written, so a sign-in a phone sends can't land between a
 * refresh's check and its write. One for the whole process, as each part makes its own store.
 */
internal val malAccountWrites = Mutex()

private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

/**
 * Says each time the TV's MyAnimeList account is saved or forgotten, such as when a phone connects it, so Settings >
 * Account can show it without the app starting again (#774). One for the whole process, like [malAccountWrites].
 */
public val malAccountChanges: SharedFlow<Unit> = changes.asSharedFlow()

/** Tells [malAccountChanges] the account was saved or forgotten. */
internal fun malAccountChanged() {
    changes.tryEmit(Unit)
}

/**
 * The MyAnimeList user this TV mirrors to, or null. An account kept for another AniList user than [aniListUser], or for
 * none, isn't used, so it doesn't count.
 */
public fun MalAccountStore.connectedUser(aniListUser: Int?): MalProfile? =
    readMalAccount()?.takeIf { aniListUser != null && it.aniListUserId == aniListUser }?.profile

/** Remove MyAnimeList, and signing out of AniList: forgets the account, between any other check and write. */
public suspend fun MalAccountStore.removeMalAccount() {
    malAccountWrites.withLock { clearMalAccount() }
    malAccountChanged()
}

/**
 * The TV's MyAnimeList account for [MalMirror]. It's only used while the AniList user it was sent for is still signed in
 * ([aniListUser]); otherwise it's forgotten. It refreshes the token when less than a day is left, and when asked to
 * because MyAnimeList refused it. A refresh MyAnimeList refuses for good forgets the account; after one that fails
 * another way, such as with no network, the next waits 5 minutes. Refreshes take turns, because each one revokes the
 * refresh token it used.
 */
public class MalTvAccess(
    private val store: MalAccountStore,
    private val aniListUser: suspend () -> Int?,
    private val renew: suspend (MalToken) -> MalResult<MalToken>,
    private val now: () -> Long,
) : MalAccess {
    private val refreshes = Mutex()
    private var retryAt = 0L

    override suspend fun signedIn(refresh: Boolean): MalSignedIn? =
        refreshes.withLock {
            val account = store.readMalAccount() ?: return@withLock null
            if (account.aniListUserId != aniListUser()) {
                return@withLock null.also { writeIfUnchanged(account) { store.clearMalAccount() } }
            }
            val left = account.token.expiresAtEpochSeconds - now()
            if (!refresh && left > REFRESH_BEFORE_SECONDS) return@withLock account.signedIn()
            if (now() < retryAt) return@withLock account.signedIn().takeIf { !refresh && left > 0 }
            val result = renew(account.token)
            if (result is MalResult.Failure && result.error != MalError.InvalidGrant) retryAt = now() + RETRY_SECONDS
            when (result) {
                is MalResult.Success -> {
                    // If a phone sent a new sign-in meanwhile, that one stays, and this refresh is dropped.
                    val renewed = MalAccount(account.profile, result.value, account.aniListUserId)
                    if (writeIfUnchanged(account) { store.saveMalAccount(renewed) }) renewed.signedIn() else null
                }

                is MalResult.Failure -> {
                    when {
                        result.error == MalError.InvalidGrant -> null.also { writeIfUnchanged(account) { store.clearMalAccount() } }

                        // Couldn't refresh early, such as with no network: the old token still works for now.
                        !refresh && left > 0 -> account.signedIn()

                        else -> null
                    }
                }
            }
        }

    /** The MyAnimeList user kept for the AniList user signed in now, whether or not their token can be refreshed. */
    override suspend fun userId(): Long? =
        store
            .readMalAccount()
            ?.takeIf { it.aniListUserId == aniListUser() }
            ?.profile
            ?.id

    /** Runs [write] if the saved account is still [account], and says whether it did. */
    private suspend fun writeIfUnchanged(
        account: MalAccount,
        write: () -> Unit,
    ): Boolean =
        malAccountWrites
            .withLock {
                val unchanged = store.readMalAccount()?.token?.refreshToken == account.token.refreshToken
                if (unchanged) write()
                unchanged
            }.also { if (it) malAccountChanged() }

    private fun MalAccount.signedIn() = MalSignedIn(profile.id, token.accessToken)

    private companion object {
        const val REFRESH_BEFORE_SECONDS = 86_400L
        const val RETRY_SECONDS = 300L
    }
}
