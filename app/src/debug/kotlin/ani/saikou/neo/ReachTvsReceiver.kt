package ani.saikou.neo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import ani.saikou.neo.shared.pairing.PairingException
import ani.saikou.neo.shared.pairing.PrefsPairedTvStore
import ani.saikou.neo.shared.pairing.PrefsReportsFromTvsStore
import ani.saikou.neo.shared.pairing.TvForgotPhoneException
import ani.saikou.neo.shared.pairing.collectReportsFromTvs
import ani.saikou.neo.shared.pairing.reachTv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Debug builds only: tries to reach each of Your TVs over the saved keys (ADR 0044) and logs the result to logcat under
 * the tag "ReachTvs", so the link can be tested before any screen uses it. With the extra `reports`, it collects the
 * reports waiting on each TV instead (ADR 0063) and logs them with every report this phone has kept.
 *
 * `adb shell am broadcast -n ani.saikou.neo.preview/ani.saikou.neo.ReachTvsReceiver [--ez reports true]`
 */
class ReachTvsReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (intent.getBooleanExtra("reports", false)) {
                    val collected = collectReportsFromTvs(context)
                    Log.i(
                        TAG,
                        "Collected ${collected.reports.map { it.code }}, signed in ${collected.signedIn}, kept ${PrefsReportsFromTvsStore(
                            context,
                        ).read().map { "${it.code} from ${it.tvName}" }}",
                    )
                    return@launch
                }
                PrefsPairedTvStore(context).readTvs().forEach { tv ->
                    val started = System.currentTimeMillis()
                    val outcome =
                        try {
                            reachTv(context, tv).close()
                            "reached"
                        } catch (_: TvForgotPhoneException) {
                            "removed this phone"
                        } catch (e: PairingException) {
                            "couldn't be reached: ${e.stackTraceToString()}"
                        }
                    Log.i(TAG, "${tv.name} after ${System.currentTimeMillis() - started} ms: $outcome")
                }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        const val TAG = "ReachTvs"
    }
}
