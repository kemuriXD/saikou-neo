package ani.saikou.neo.shared.pairing

import android.content.Context
import ani.saikou.neo.shared.log.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.ServerSocket

private const val TAG = "Pairing"

/**
 * Lets paired phones reach this TV while the app is open (ADR 0044): listens on the TV's local network address and
 * advertises the port under the TV's ID. Call [start] when the app comes to the foreground and [stop] when it leaves.
 * Each phone that gets through goes to [onPhone]; its connection closes when [onPhone] returns.
 */
public class TvReachability(
    context: Context,
    private val onPhone: suspend (ReachedPhone) -> Unit = {},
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
        val listener = ReconnectListener(tvId, KeystoreIdentityKey, PrefsPairedPhoneStore(context), ServerSocket(0, BACKLOG, address))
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
