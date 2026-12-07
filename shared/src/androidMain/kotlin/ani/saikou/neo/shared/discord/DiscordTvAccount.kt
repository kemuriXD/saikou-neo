package ani.saikou.neo.shared.discord

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The Discord grant a phone sent this TV, who it belongs to, and [clientId], the Discord app that issued it, which must
 * refresh and revoke it (ADR 0045). The tokens never show in text.
 */
public class DiscordTvAccount(
    public val profile: DiscordProfile,
    public val grant: DiscordGrant,
    public val clientId: String,
) {
    override fun toString(): String = "DiscordTvAccount(${profile.username}, [redacted])"
}

/** Where the TV keeps its [DiscordTvAccount]. Reads and writes block, so call them off the main thread. */
public interface DiscordAccountStore {
    public fun readDiscordAccount(): DiscordTvAccount?

    /** Whether it was saved. A Keystore that can't seal it leaves nothing saved. */
    public fun saveDiscordAccount(account: DiscordTvAccount): Boolean

    /** Forgets the account, and that Discord ended the last one. */
    public fun clearDiscordAccount()

    /** Whether Discord ended the last grant, such as from Authorized Apps, so Settings can say so. Saving a grant forgets it. */
    public fun discordEndedIt(): Boolean = false

    /** Notes that Discord ended the grant, after [clearDiscordAccount]. */
    public fun markDiscordEndedIt() {}
}

/**
 * Held while the TV's Discord account is checked and written, so a grant or a Disconnect a phone sends can't land
 * between a refresh's check and its write. One for the whole process, as each part makes its own store.
 */
internal val discordAccountWrites = Mutex()

/**
 * Held for each refresh, for the whole process. The status and Settings each have a [DiscordTvAccess], and two refreshes
 * of one grant at once would have Discord refuse the second, which would end the grant.
 */
private val discordRefreshes = Mutex()

/** A Discord access token to use, or why there isn't one. */
public sealed interface DiscordToken {
    public data class Ready(
        val accessToken: String,
    ) : DiscordToken {
        override fun toString(): String = "Ready([redacted])"
    }

    /** There's a grant, but no token works right now, such as with no network. Try again later. */
    public data object Unavailable : DiscordToken

    /** No grant, or Discord ended it for good, such as when the person removed the app from Authorized Apps. */
    public data object Disconnected : DiscordToken
}

/**
 * The TV's Discord access token for the status (ADR 0045). It refreshes the grant through [renew] when less than an
 * hour is left, and when Discord refused the access token. Refreshes take turns, because Discord replaces the refresh
 * token each time: a second caller that was refused the same token gets the one the first refresh brought. A refresh
 * only writes if the saved grant is still the one it started from, so a grant or Disconnect a phone sent meanwhile
 * always wins, and the grant the refresh brought goes to [drop] to be revoked, as nothing else holds it.
 */
public class DiscordTvAccess(
    private val store: DiscordAccountStore,
    private val renew: suspend (clientId: String, DiscordGrant) -> DiscordAuthResult<DiscordGrant>,
    private val drop: suspend (clientId: String, DiscordGrant) -> Unit,
    private val now: () -> Long,
) {
    /** A token to use. Pass [refused] when Discord refused that access token, so it's refreshed. */
    public suspend fun token(refused: String? = null): DiscordToken =
        discordRefreshes.withLock {
            val account = store.readDiscordAccount() ?: return@withLock DiscordToken.Disconnected
            val grant = account.grant
            val left = grant.expiresAtEpochSeconds - now()
            val wasRefused = refused != null && refused == grant.accessToken
            if (!wasRefused && left > REFRESH_BEFORE_SECONDS) return@withLock DiscordToken.Ready(grant.accessToken)
            // Once asked, Discord retires the old refresh token, so the new grant is kept or revoked even if the caller
            // is cancelled meanwhile. Otherwise it would stay live with Discord with nothing left to end it.
            withContext(NonCancellable) { refresh(account, grant, wasRefused, left) }
        }

    private suspend fun refresh(
        account: DiscordTvAccount,
        grant: DiscordGrant,
        wasRefused: Boolean,
        left: Long,
    ): DiscordToken {
        val result = renew(account.clientId, grant)
        val written =
            when {
                result is DiscordAuthResult.Success -> {
                    writeIfUnchanged(
                        grant,
                    ) { store.saveDiscordAccount(DiscordTvAccount(account.profile, result.value, account.clientId)) }
                }

                result is DiscordAuthResult.Failure && result.error == DiscordAuthError.InvalidGrant -> {
                    writeIfUnchanged(grant) {
                        store.clearDiscordAccount()
                        store.markDiscordEndedIt()
                    }
                }

                else -> {
                    true
                }
            }
        if (!written && result is DiscordAuthResult.Success) drop(account.clientId, result.value)
        return when {
            // A phone sent a grant or a Disconnect meanwhile: that wins, and this refresh is dropped.
            !written -> store.readDiscordAccount()?.let { DiscordToken.Ready(it.grant.accessToken) } ?: DiscordToken.Disconnected

            result is DiscordAuthResult.Success -> DiscordToken.Ready(result.value.accessToken)

            (result as DiscordAuthResult.Failure).error == DiscordAuthError.InvalidGrant -> DiscordToken.Disconnected

            // Couldn't refresh early, such as with no network: the old token still works for now.
            !wasRefused && left > 0 -> DiscordToken.Ready(grant.accessToken)

            else -> DiscordToken.Unavailable
        }
    }

    /** Runs [write] if the saved grant is still [grant], and says whether it did. */
    private suspend fun writeIfUnchanged(
        grant: DiscordGrant,
        write: () -> Unit,
    ): Boolean =
        discordAccountWrites.withLock {
            val unchanged = store.readDiscordAccount()?.grant?.refreshToken == grant.refreshToken
            if (unchanged) write()
            unchanged
        }

    private companion object {
        const val REFRESH_BEFORE_SECONDS = 3_600L
    }
}
