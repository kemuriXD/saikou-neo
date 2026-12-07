package ani.saikou.neo.shared.pairing

import android.content.Context
import ani.saikou.neo.shared.account.KeystoreAccountStore
import ani.saikou.neo.shared.account.KeystoreMalAccountStore
import ani.saikou.neo.shared.account.MalProfile
import ani.saikou.neo.shared.account.MalToken
import ani.saikou.neo.shared.discord.DiscordAuthClient
import ani.saikou.neo.shared.discord.DiscordGrant
import ani.saikou.neo.shared.discord.DiscordTvAccess
import ani.saikou.neo.shared.discord.KeystoreDiscordAccountStore
import ani.saikou.neo.shared.log.AppLog
import ani.saikou.neo.shared.report.PhoneHandOffs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

private const val TAG = "Pairing"
private const val DISCORD_WAIT_SECONDS = 5L

/**
 * Lets paired phones reach this TV while the app is open (ADR 0044): listens on the TV's local network address and
 * advertises the port under the TV's ID. Call [start] when the app comes to the foreground and [stop] when it leaves.
 * Each phone that gets through goes to [onPhone], which by default hands it the reports waiting for it (ADR 0063) and
 * tells it whether this TV is signed in (#602), keeps the MyAnimeList sign-in it sent (ADR 0082), or connects or
 * disconnects Discord (ADR 0045); its connection closes when [onPhone] returns.
 */
public class TvReachability(
    context: Context,
    private val onPhone: suspend (ReachedPhone) -> Unit = {
        val app = context.applicationContext
        val aniList = KeystoreAccountStore(app)
        servePhone(
            it,
            reportsForPhones(app),
            aniList::hasAccount,
            { aniList.readAccount()?.profile?.id },
            KeystoreMalAccountStore(app),
            discordOnTv(app),
        ) { System.currentTimeMillis() / 1_000 }
    },
) {
    private val context = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    /** Starts listening, unless it already is. Call it from the main thread. */
    public fun start() {
        if (job?.isActive == true) return
        job = scope.launch { listen() }
    }

    /** Stops listening and drops any phone that's connected. Call it from the main thread. */
    public fun stop() {
        job?.cancel()
        job = null
    }

    private suspend fun listen() {
        // No network yet, such as just after the TV wakes: look again now and then while the app is open.
        var address = localAddress()
        while (address == null) {
            delay(NO_NETWORK_RETRY_MILLIS)
            address = localAddress()
        }
        val tvId = deviceId(context)
        val server = ServerSocket(0, BACKLOG, address)
        val listener =
            ReconnectListener(tvId, KeystoreIdentityKey, PrefsPairedPhoneStore(context), server, sessionMillis = DISCORD_SESSION_MILLIS)
        val advert = advertise(context, tvId, listener.port, REACHABLE_TV_ATTRIBUTES)
        try {
            listener.serve {
                AppLog.i(TAG, "A paired phone reached this TV")
                onPhone(it)
            }
        } catch (e: PairingException) {
            AppLog.w(TAG, "Paired phones can't reach this TV", e)
        } finally {
            advert.close()
            listener.close()
        }
    }

    private companion object {
        const val BACKLOG = 8
        const val NO_NETWORK_RETRY_MILLIS = 5_000L
    }
}

/**
 * Connects this phone to [tv], one of Your TVs, with the keys saved when they paired (ADR 0044). Throws
 * [TvForgotPhoneException] if the TV removed this phone, and [PairingException] if [tv] has no saved key, isn't on this
 * network with the app open, or isn't the TV that was paired.
 */
public suspend fun reachTv(
    context: Context,
    tv: PairedTv,
): PairingChannel {
    val key = tv.key ?: throw PairingException("Pair with this TV again to reach it")
    val address = lookupTvById(context, tv.id) ?: throw PairingException("The TV isn't on this network with the app open")
    val phoneId = withContext(Dispatchers.IO) { deviceId(context.applicationContext) }
    return reconnectToTv(address.host, address.port, tv.id, key, phoneId, KeystoreIdentityKey)
}

/**
 * Sends a MyAnimeList sign-in this phone just got, [profile] and [token], to [tv] for it to keep and refresh (ADR 0082).
 * Forget [token] afterwards: each TV refreshes its own. Throws [TvForgotPhoneException] if the TV removed this phone, and [PairingException] if it can't be
 * reached or doesn't answer.
 */
public suspend fun sendMalGrantToTv(
    context: Context,
    tv: PairedTv,
    profile: MalProfile,
    token: MalToken,
): MalGrantResult = sendMalGrant(reachTv(context, tv), profile, token) { System.currentTimeMillis() / 1_000 }

/**
 * Sends a Discord grant this phone just got for [tv] from the Discord app [clientId] to it, for the TV to check, keep and refresh (ADR 0045). Forget
 * [grant] afterwards: each TV refreshes its own. Throws [TvForgotPhoneException] if the TV removed this phone, and
 * [PairingException] if it can't be reached or doesn't answer.
 */
public suspend fun sendDiscordGrantToTv(
    context: Context,
    tv: PairedTv,
    clientId: String,
    grant: DiscordGrant,
): DiscordGrantResult = sendDiscordGrant(reachTv(context, tv), clientId, grant) { System.currentTimeMillis() / 1_000 }

/**
 * Disconnects Discord on [tv]: it clears its status, revokes its grant and deletes it (ADR 0045). Throws
 * [TvForgotPhoneException] if the TV removed this phone, and [PairingException] if it can't be reached or doesn't answer.
 */
public suspend fun disconnectDiscordOnTv(
    context: Context,
    tv: PairedTv,
): Unit = sendDiscordDisconnect(reachTv(context, tv))

/**
 * Discord on this TV for the link. [clearStatus] takes down the status the TV shows; until the status lands (#431)
 * there's none to clear.
 */
public fun discordOnTv(
    context: Context,
    clearStatus: suspend (DiscordGrant) -> Unit = {},
): DiscordOnTv = discordOnTv(context, discordClient(), clearStatus)

private fun discordOnTv(
    context: Context,
    client: DiscordAuthClient,
    clearStatus: suspend (DiscordGrant) -> Unit,
) = DiscordOnTv(
    KeystoreDiscordAccountStore(context.applicationContext),
    client::profile,
    client::revoke,
    clearStatus,
) { System.currentTimeMillis() / 1_000 }

/**
 * Discord for this TV's Settings > Account (#437): who's connected, whether Discord still takes the grant, and
 * Disconnect. [clearStatus] is as for [discordOnTv].
 */
public fun discordOnThisTv(
    context: Context,
    clearStatus: suspend (DiscordGrant) -> Unit = {},
): DiscordOnThisTv {
    val client = discordClient()
    val discord = discordOnTv(context, client, clearStatus)
    val access =
        DiscordTvAccess(
            discord.store,
            renew = { clientId, grant -> client.refresh(clientId, grant, discord.now()) },
            drop = { clientId, grant -> client.revoke(clientId, grant) },
            now = discord.now,
        )
    return DiscordOnThisTv(discord, access)
}

// Short waits, so checking a grant and revoking one both fit in a phone's connection.
private fun discordClient() =
    DiscordAuthClient(
        OkHttpClient
            .Builder()
            .connectTimeout(DISCORD_WAIT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(DISCORD_WAIT_SECONDS, TimeUnit.SECONDS)
            .writeTimeout(DISCORD_WAIT_SECONDS, TimeUnit.SECONDS)
            .build(),
    )

/** The TV's reports waiting for its paired phones (ADR 0063). */
public fun reportsForPhones(context: Context): ReportsForPhones {
    val app = context.applicationContext
    return ReportsForPhones(PrefsWaitingReportStore(app), PrefsPairedPhoneStore(app)) { System.currentTimeMillis() / 1_000 }
}

/**
 * Reaches each of Your TVs that has a saved key, one after another, and saves the reports waiting there for this phone
 * (ADR 0063). A TV that can't be reached is skipped. Gives the reports collected this time, and whether each TV reached
 * is signed in (#602) and has MyAnimeList (#663), which speak another pairing format (#611), and which it reached. Never throws but for cancellation, as it runs whenever the app comes to the foreground.
 */
public suspend fun collectReportsFromTvs(context: Context): CollectedFromTvs {
    val app = context.applicationContext
    return withContext(Dispatchers.IO) {
        collectFrom(PrefsPairedTvStore(app).readTvs(), PrefsReportsFromTvsStore(app)) { reachTv(app, it) }
    }
}

/** [collectReportsFromTvs] for [tvs], reaching each through [reach] and saving to [inbox]. */
internal suspend fun collectFrom(
    tvs: List<PairedTv>,
    inbox: ReportsFromTvsStore,
    reach: suspend (PairedTv) -> PairingChannel,
): CollectedFromTvs {
    val signedIn = mutableMapOf<String, Boolean>()
    val myAnimeList = mutableMapOf<String, Boolean>()
    val outdated = mutableMapOf<String, OutdatedSide>()
    val reached = mutableSetOf<String>()
    val reports =
        tvs.filter { it.key != null }.flatMap { tv ->
            val fromTv = { report: CollectedReport -> ReportFromTv(report.code, report.secret, report.sentAtEpochSeconds, tv.id, tv.name) }
            try {
                val collected = collectReports(reach(tv)) { got -> inbox.add(got.map(fromTv)) }
                reached += tv.id
                collected.signedIn?.let { signedIn[tv.id] = it }
                collected.myAnimeList?.let { myAnimeList[tv.id] = it }
                collected.reports.map(fromTv)
            } catch (e: CancellationException) {
                throw e
            } catch (e: PairingFormatException) {
                AppLog.i(TAG, "A paired TV speaks another pairing format: update the ${e.outdated}")
                outdated[tv.id] = e.outdated
                emptyList()
            } catch (e: PairingException) {
                AppLog.i(TAG, "Couldn't collect reports from a TV: ${e.message}")
                emptyList()
            } catch (e: Exception) {
                // Such as the Keystore or service discovery failing, or the reports not saving, so the TV keeps them.
                AppLog.w(TAG, "Couldn't collect reports from a TV", e)
                emptyList()
            }
        }
    return CollectedFromTvs(reports, signedIn, myAnimeList, outdated, reached)
}

/** Add details on my phone on this TV: keeps a sent report's code for its paired phones (#560, ADR 0063). */
public class PairedPhoneHandOffs(
    context: Context,
) : PhoneHandOffs {
    private val context = context.applicationContext

    override suspend fun anyPhone(): Boolean = withContext(Dispatchers.IO) { PrefsPairedPhoneStore(context).readPhones().isNotEmpty() }

    override suspend fun handOff(
        code: String,
        secret: String,
    ): List<String> = withContext(Dispatchers.IO) { reportsForPhones(context).keep(code, secret).map { it.name } }
}
