package ani.saikou.neo.shared.discord

import ani.saikou.neo.shared.discord.status.DiscordAccess
import ani.saikou.neo.shared.discord.status.DiscordActivity
import ani.saikou.neo.shared.discord.status.DiscordStatusApi
import ani.saikou.neo.shared.discord.status.DiscordStatusSettings
import ani.saikou.neo.shared.discord.status.HeadlessResult
import ani.saikou.neo.shared.discord.status.TvDiscordSettingsStore
import java.io.IOException

/**
 * The TV's grant as the status uses it (#436). No grant gives no token, so nothing goes to Discord. A token that can't
 * be had right now, such as with no network, is an [IOException], which the status tries again a minute later.
 */
internal class DiscordTvStatusAccess(
    private val access: DiscordTvAccess,
    private val store: DiscordAccountStore,
) : DiscordAccess {
    // The token last handed out, which is the one Discord refused when a refresh is asked for.
    @Volatile private var last: String? = null

    /** The Discord app that issued the grant last read, which the status must go out as. */
    @Volatile var clientId: String? = null
        private set

    override suspend fun accessToken(): String? = use(access.token())

    override suspend fun refresh(): String? = use(access.token(refused = last))

    private fun use(token: DiscordToken): String? =
        when (token) {
            is DiscordToken.Ready -> {
                clientId = store.readDiscordAccount()?.clientId
                token.accessToken.also { last = it }
            }

            DiscordToken.Disconnected -> {
                null
            }

            DiscordToken.Unavailable -> {
                throw IOException("No Discord token for now")
            }
        }
}

/** The headless sessions endpoint as the Discord app that issued the TV's grant, which [client] gives by its ID. */
internal class DiscordTvStatusApi(
    private val access: DiscordTvStatusAccess,
    private val client: (applicationId: String) -> DiscordStatusApi,
) : DiscordStatusApi {
    override suspend fun show(
        accessToken: String,
        activity: DiscordActivity,
        session: String?,
    ): HeadlessResult = access.clientId?.let { client(it).show(accessToken, activity, session) } ?: HeadlessResult.Failed

    override suspend fun delete(
        accessToken: String,
        session: String,
    ): HeadlessResult = access.clientId?.let { client(it).delete(accessToken, session) } ?: HeadlessResult.Failed
}

/** The TV's status settings, read from [store] once and then kept, so the player can ask on every check. */
internal class CachedTvDiscordSettings(
    private val store: TvDiscordSettingsStore,
) : TvDiscordSettingsStore {
    @Volatile private var settings: DiscordStatusSettings? = null

    override fun read(): DiscordStatusSettings = settings ?: store.read().also { settings = it }

    override fun save(settings: DiscordStatusSettings): Boolean = store.save(settings).also { if (it) this.settings = settings }
}
