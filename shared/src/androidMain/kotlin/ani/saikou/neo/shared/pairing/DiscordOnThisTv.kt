package ani.saikou.neo.shared.pairing

import ani.saikou.neo.shared.discord.DiscordAuthError
import ani.saikou.neo.shared.discord.DiscordAuthResult
import ani.saikou.neo.shared.discord.DiscordProfile
import ani.saikou.neo.shared.discord.DiscordToken
import ani.saikou.neo.shared.discord.DiscordTvAccess

/** Discord on this TV, for Settings > Account (#437). */
public sealed interface TvDiscord {
    /** A phone connected [profile]'s Discord to this TV. */
    public data class Connected(
        val profile: DiscordProfile,
    ) : TvDiscord

    /** Not connected. [endedByDiscord] when Discord ended the last grant, such as from Authorized Apps (ADR 0045). */
    public data class NotConnected(
        val endedByDiscord: Boolean,
    ) : TvDiscord
}

/**
 * The TV's own view of its Discord grant, for Settings: who it belongs to, whether Discord still takes it, and
 * Disconnect, which does what a phone's Disconnect does.
 */
public class DiscordOnThisTv internal constructor(
    private val discord: DiscordOnTv,
    private val access: DiscordTvAccess,
) {
    /** What the TV keeps, without asking Discord. Blocks, so call it off the main thread. */
    public fun read(): TvDiscord =
        discord.store.readDiscordAccount()?.let { TvDiscord.Connected(it.profile) }
            ?: TvDiscord.NotConnected(discord.store.discordEndedIt())

    /**
     * Asks Discord whether the grant still works, refreshing it once if Discord refused its access token. A grant
     * Discord ended is deleted and shows as not connected. Without a network it stays connected.
     */
    public suspend fun check(): TvDiscord {
        val token = access.token()
        val account = discord.store.readDiscordAccount()
        if (token is DiscordToken.Ready && account != null && account.grant.accessToken == token.accessToken) {
            val answer = discord.check(account.grant)
            // A refresh Discord refuses for good deletes the grant and notes that Discord ended it.
            if (answer is DiscordAuthResult.Failure && answer.error == DiscordAuthError.SignedOut) access.token(refused = token.accessToken)
        }
        return read()
    }

    /** Disconnect in Settings: deletes the grant, clears the status and revokes the grant with Discord. */
    public suspend fun disconnect(): Unit = disconnectDiscord(discord)
}
