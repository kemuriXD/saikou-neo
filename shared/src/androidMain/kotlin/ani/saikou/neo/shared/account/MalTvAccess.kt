package ani.saikou.neo.shared.account

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The MyAnimeList account a phone sent this TV (ADR 0082). The tokens never show in text. */
public class MalAccount(
    public val profile: MalProfile,
    public val token: MalToken,
) {
    override fun toString(): String = "MalAccount(${profile.name}, [redacted])"
}

/** Where the TV keeps its [MalAccount]. Reads and writes block, so call them off the main thread. */
public interface MalAccountStore {
    public fun readMalAccount(): MalAccount?

    public fun saveMalAccount(account: MalAccount)

    public fun clearMalAccount()
}

/**
 * The TV's MyAnimeList account for [MalMirror]. It refreshes the token when less than a day is left, and when asked
 * to because MyAnimeList refused it. A refresh MyAnimeList refuses for good forgets the account. Refreshes take turns,
 * because each one revokes the refresh token it used.
 */
public class MalTvAccess(
    private val store: MalAccountStore,
    private val renew: suspend (MalToken) -> MalResult<MalToken>,
    private val now: () -> Long,
) : MalAccess {
    private val lock = Mutex()

    override suspend fun signedIn(refresh: Boolean): MalSignedIn? =
        lock.withLock {
            val account = store.readMalAccount() ?: return@withLock null
            val left = account.token.expiresAtEpochSeconds - now()
            if (!refresh && left > REFRESH_BEFORE_SECONDS) return@withLock account.signedIn()
            val result = renew(account.token)
            // A phone sent a new sign-in meanwhile: that one stays, whatever this refresh did.
            if (store.readMalAccount()?.token?.refreshToken != account.token.refreshToken) return@withLock null
            when (result) {
                is MalResult.Success -> {
                    MalAccount(account.profile, result.value).also(store::saveMalAccount).signedIn()
                }

                is MalResult.Failure -> {
                    when {
                        result.error == MalError.InvalidGrant -> null.also { store.clearMalAccount() }

                        // Couldn't refresh early, such as with no network: the old token still works for now.
                        !refresh && left > 0 -> account.signedIn()

                        else -> null
                    }
                }
            }
        }

    private fun MalAccount.signedIn() = MalSignedIn(profile.id, token.accessToken)

    private companion object {
        const val REFRESH_BEFORE_SECONDS = 86_400L
    }
}
