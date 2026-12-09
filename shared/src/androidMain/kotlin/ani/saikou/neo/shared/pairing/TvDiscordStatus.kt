package ani.saikou.neo.shared.pairing

import android.content.Context
import ani.saikou.neo.shared.discord.CachedTvDiscordSettings
import ani.saikou.neo.shared.discord.DiscordGrant
import ani.saikou.neo.shared.discord.DiscordTvAccess
import ani.saikou.neo.shared.discord.DiscordTvStatusAccess
import ani.saikou.neo.shared.discord.DiscordTvStatusApi
import ani.saikou.neo.shared.discord.KeystoreDiscordAccountStore
import ani.saikou.neo.shared.discord.status.DiscordActivity
import ani.saikou.neo.shared.discord.status.DiscordStatus
import ani.saikou.neo.shared.discord.status.DiscordStatusSettings
import ani.saikou.neo.shared.discord.status.HeadlessSessionsClient
import ani.saikou.neo.shared.discord.status.KeystoreDiscordSessionStore
import ani.saikou.neo.shared.discord.status.PrefsTvDiscordSettingsStore
import ani.saikou.neo.shared.discord.status.TvDiscordSettingsStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * This TV's Discord status (ADR 0045, #436): what's playing, shown with the TV's own grant and the last settings a phone
 * sent. All the work happens in the background, so [show] and [clear] return at once and never hold the player up.
 * Without a grant nothing goes to Discord. Get it with [tvDiscordStatus].
 */
public class TvDiscordStatus internal constructor(
    private val status: DiscordStatus,
    private val access: DiscordTvStatusAccess,
    internal val settingsStore: TvDiscordSettingsStore,
) {
    public fun show(activity: DiscordActivity): Unit = status.show(activity)

    public fun clear(): Unit = status.clear()

    /** Clears the status with [grant] from Discord app [clientId], which Disconnect has just deleted, before it's revoked. */
    public suspend fun clearWith(
        clientId: String,
        grant: DiscordGrant,
    ) {
        access.remember(grant.accessToken, clientId)
        status.clearWith(grant.accessToken)
    }

    /** The last settings a phone sent. Quick, after the first read, which [tvDiscordStatus] starts in the background. */
    public fun settings(): DiscordStatusSettings = settingsStore.read()
}

@Volatile private var tvStatus: TvDiscordStatus? = null

/** This TV's Discord status, one for the whole process, so the player, the link and Settings share one session. */
public fun tvDiscordStatus(context: Context): TvDiscordStatus =
    tvStatus ?: synchronized(TvDiscordStatus::class) {
        tvStatus ?: newTvDiscordStatus(context.applicationContext).also { tvStatus = it }
    }

private fun newTvDiscordStatus(
    app: Context,
    io: CoroutineDispatcher = Dispatchers.IO,
): TvDiscordStatus {
    val scope = CoroutineScope(SupervisorJob() + io)
    val accounts = KeystoreDiscordAccountStore(app)
    val auth = discordClient()
    val access =
        DiscordTvStatusAccess(
            DiscordTvAccess(
                accounts,
                renew = { clientId, grant -> auth.refresh(clientId, grant, System.currentTimeMillis() / 1_000) },
                drop = { clientId, grant -> auth.revoke(clientId, grant) },
                now = { System.currentTimeMillis() / 1_000 },
            ),
            accounts,
        )
    val clients = ConcurrentHashMap<String, HeadlessSessionsClient>()
    val api = DiscordTvStatusApi(access) { id -> clients.getOrPut(id) { HeadlessSessionsClient(id) } }
    val settings = CachedTvDiscordSettings(PrefsTvDiscordSettingsStore(app))
    val status = DiscordStatus(api, access, KeystoreDiscordSessionStore(app), scope)
    status.start()
    scope.launch { settings.read() }
    return TvDiscordStatus(status, access, settings)
}
