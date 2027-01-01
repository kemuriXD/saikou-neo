package ani.saikou.neo.shared.pairing

import android.content.Context
import android.os.Build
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
import ani.saikou.neo.shared.sources.OfferResult
import ani.saikou.neo.shared.sources.PickedSources
import ani.saikou.neo.shared.sources.SourcesOnTv
import ani.saikou.neo.shared.sources.TvSources
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

private const val TAG = "Pairing"
private const val DISCORD_WAIT_SECONDS = 5L

/**
 * Lets paired phones reach this TV while the app is open (ADR 0044): listens on the TV's local network address and
 * advertises the port under the TV's ID. Call [start] when the app comes to the foreground and [stop] when it leaves.
 * Each phone that gets through goes to [onPhone], which by default hands it the reports waiting for it (ADR 0063) and
 * tells it whether this TV is signed in (#602), keeps the MyAnimeList sign-in it sent (ADR 0082), connects or
 * disconnects Discord, keeps the Discord status settings it sent (ADR 0045), or tells it what [sources] this TV has and
 * shows the ones it sends (#773); its connection closes when [onPhone] returns.
 */
public class TvReachability(
    context: Context,
    sources: SourcesOnTv? = null,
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
            discordSettings = tvDiscordStatus(app).settingsStore,
            sources = sources,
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
        val tvId = deviceId(context)
        // Nothing here may throw but cancellation, as an exception in [scope] would close the app.
        val server = listenWhenReachable(::localAddress, { ServerSocket(0, BACKLOG, it) }, NO_NETWORK_RETRY_MILLIS)
        val listener =
            try {
                ReconnectListener(tvId, KeystoreIdentityKey, PrefsPairedPhoneStore(context), server, sessionMillis = DISCORD_SESSION_MILLIS)
            } catch (e: IOException) {
                // Setting the socket's timeout failed.
                AppLog.w(TAG, "Paired phones can't reach this TV", e)
                server.close()
                return
            }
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
 * A server socket on the address [lookup] finds, made by [bind]. With no address yet, such as just after the TV wakes, or
 * a lookup or bind that fails, as when the network changes, it looks again every [retryMillis] while the app is open.
 * Neither [lookup] nor [bind] suspends, so nothing they throw is a cancellation.
 */
@Suppress("TooGenericExceptionCaught") // A failure here runs where nothing would catch it, which would close the app.
internal suspend fun listenWhenReachable(
    lookup: () -> InetAddress?,
    bind: (InetAddress) -> ServerSocket,
    retryMillis: Long,
): ServerSocket {
    var failing = false
    while (true) {
        try {
            lookup()?.let { return bind(it) }
        } catch (e: Exception) {
            // Once per run of failures, not every few seconds while it lasts.
            if (!failing) AppLog.w(TAG, "Couldn't listen on the TV's address", e)
            failing = true
        }
        delay(retryMillis)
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
): MalGrantResult = TvTurns.take(tv.id) { sendMalGrant(reachTv(context, tv), profile, token) { System.currentTimeMillis() / 1_000 } }

/**
 * Sends a Discord grant this phone just got for [tv] from the Discord app [clientId] to it, for the TV to check, keep and refresh (ADR 0045). Forget
 * [grant] afterwards: each TV refreshes its own. Throws [DiscordGrantNotSentException] if the TV wasn't reached, so it
 * can't have the grant, and [PairingException] if it doesn't answer once it has it.
 */
public suspend fun sendDiscordGrantToTv(
    context: Context,
    tv: PairedTv,
    clientId: String,
    grant: DiscordGrant,
): DiscordGrantResult =
    TvTurns.take(tv.id) {
        val channel =
            try {
                reachTv(context, tv)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw DiscordGrantNotSentException(e)
            }
        sendDiscordGrant(channel, clientId, grant) { System.currentTimeMillis() / 1_000 }
    }

/**
 * Disconnects Discord on [tv]: it clears its status, revokes its grant and deletes it (ADR 0045). Throws
 * [TvForgotPhoneException] if the TV removed this phone, and [PairingException] if it can't be reached or doesn't answer.
 */
public suspend fun disconnectDiscordOnTv(
    context: Context,
    tv: PairedTv,
): Unit = TvTurns.take(tv.id) { sendDiscordDisconnect(reachTv(context, tv)) }

/**
 * Asks [tv] which sources it has, for Send a source without a code (#773). Throws [PairingException] if it can't be
 * reached or doesn't say, as a TV from before that doesn't.
 */
public suspend fun askTvForSources(
    context: Context,
    tv: PairedTv,
): TvSources = TvTurns.take(tv.id) { askTvSources(reachTv(context, tv)) }

/**
 * Sends [picked] to [tv], which shows them with Install and Cancel (#773). Throws [PairingException] if it can't be
 * reached or doesn't answer; it may have them then, and sending the same again is safe.
 */
public suspend fun offerSourcesToTv(
    context: Context,
    tv: PairedTv,
    picked: PickedSources,
): OfferResult = TvTurns.take(tv.id) { offerSources(reachTv(context, tv), picked) }

/** Discord on this TV for the link. [clearStatus] takes down the status the TV shows, with the grant being deleted. */
public fun discordOnTv(
    context: Context,
    clearStatus: suspend (clientId: String, DiscordGrant) -> Unit = tvDiscordStatus(context)::clearWith,
): DiscordOnTv = discordOnTv(context, discordClient(), clearStatus)

private fun discordOnTv(
    context: Context,
    client: DiscordAuthClient,
    clearStatus: suspend (clientId: String, DiscordGrant) -> Unit,
) = DiscordOnTv(
    KeystoreDiscordAccountStore(context.applicationContext),
    client::profile,
    client::revoke,
    clearStatus,
) { System.currentTimeMillis() / 1_000 }

/**
 * Discord for this TV's Settings > Connections (#437): who's connected, whether Discord still takes the grant, and
 * Disconnect. [clearStatus] is as for [discordOnTv].
 */
public fun discordOnThisTv(
    context: Context,
    clearStatus: suspend (clientId: String, DiscordGrant) -> Unit = tvDiscordStatus(context)::clearWith,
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
internal fun discordClient() =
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
 * Reaches each of Your TVs that has a saved key, all at once, and saves the reports waiting there for this phone
 * (ADR 0063). A TV that can't be reached is skipped. Gives the reports collected this time, which TVs were reached and
 * which removed this phone (#428), whether each TV reached is signed in (#602) and has MyAnimeList (#663), and which
 * speak another pairing format (#611). Never throws but for cancellation, as it runs whenever the app comes to the
 * foreground.
 */
public suspend fun collectReportsFromTvs(context: Context): CollectedFromTvs {
    val app = context.applicationContext
    return withContext(Dispatchers.IO) {
        // Before Android 14, service discovery resolves one service at a time and turns the others away.
        val maxAtOnce = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) Int.MAX_VALUE else 1
        collectFrom(PrefsPairedTvStore(app).readTvs(), PrefsReportsFromTvsStore(app), maxAtOnce) { reachTv(app, it) }
    }
}

/**
 * What one TV gave [collectFrom]: its reports, that it removed this phone, that it speaks another pairing format, or
 * nothing when it wasn't reached.
 */
private sealed interface FromOneTv {
    data class Reached(
        val tv: PairedTv,
        val collected: CollectedFromTv,
    ) : FromOneTv

    data class RemovedPhone(
        val tv: PairedTv,
    ) : FromOneTv

    data class Outdated(
        val tv: PairedTv,
        val side: OutdatedSide,
    ) : FromOneTv

    data object Missed : FromOneTv
}

/**
 * [collectReportsFromTvs] for [tvs], reaching each through [reach] and saving to [inbox]. Up to [maxAtOnce] TVs are
 * reached at the same time, so one that's away doesn't hold up the rest; [inbox] is only used by one at a time.
 */
internal suspend fun collectFrom(
    tvs: List<PairedTv>,
    inbox: ReportsFromTvsStore,
    maxAtOnce: Int = Int.MAX_VALUE,
    reach: suspend (PairedTv) -> PairingChannel,
): CollectedFromTvs {
    val inboxLock = Any()
    val reaching = Semaphore(maxAtOnce.coerceIn(1, maxOf(tvs.size, 1)))
    val results =
        coroutineScope {
            tvs
                .filter { it.key != null }
                .map { tv ->
                    // Its turn first, so a TV busy with something else doesn't hold a place another TV could use (#703).
                    async { TvTurns.take(tv.id) { reaching.withPermit { collectOne(tv, inbox, inboxLock, reach) } } }
                }.awaitAll()
        }
    val reached = results.filterIsInstance<FromOneTv.Reached>()
    return CollectedFromTvs(
        reports =
            reached.flatMap { (tv, collected) -> collected.reports.map { it.from(tv) } },
        signedIn = reached.mapNotNull { (tv, collected) -> collected.signedIn?.let { tv.id to it } }.toMap(),
        myAnimeList = reached.mapNotNull { (tv, collected) -> collected.myAnimeList?.let { tv.id to it } }.toMap(),
        outdated = results.filterIsInstance<FromOneTv.Outdated>().associate { it.tv.id to it.side },
        reached = reached.map { it.tv.id }.toSet(),
        removedPhone = results.filterIsInstance<FromOneTv.RemovedPhone>().map { it.tv.id }.toSet(),
    )
}

/** Reaches [tv] for [collectFrom], saving its reports to [inbox] while holding [inboxLock]. */
private suspend fun collectOne(
    tv: PairedTv,
    inbox: ReportsFromTvsStore,
    inboxLock: Any,
    reach: suspend (PairedTv) -> PairingChannel,
): FromOneTv =
    try {
        FromOneTv.Reached(tv, collectReports(reach(tv)) { got -> synchronized(inboxLock) { inbox.add(got.map { it.from(tv) }) } })
    } catch (e: CancellationException) {
        throw e
    } catch (_: TvForgotPhoneException) {
        AppLog.i(TAG, "A TV removed this phone, so it has to pair again")
        FromOneTv.RemovedPhone(tv)
    } catch (e: PairingFormatException) {
        AppLog.i(TAG, "A paired TV speaks another pairing format: update the ${e.outdated}")
        FromOneTv.Outdated(tv, e.outdated)
    } catch (e: PairingException) {
        AppLog.i(TAG, "Couldn't collect reports from a TV: ${e.message}")
        FromOneTv.Missed
    } catch (e: Exception) {
        // Such as the Keystore or service discovery failing, or the reports not saving, so the TV keeps them.
        AppLog.w(TAG, "Couldn't collect reports from a TV", e)
        FromOneTv.Missed
    }

private fun CollectedReport.from(tv: PairedTv) = ReportFromTv(code, secret, sentAtEpochSeconds, tv.id, tv.name)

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
