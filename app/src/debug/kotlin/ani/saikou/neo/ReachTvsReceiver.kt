package ani.saikou.neo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import ani.saikou.neo.shared.account.MalAccount
import ani.saikou.neo.shared.account.MalProfile
import ani.saikou.neo.shared.account.MalToken
import ani.saikou.neo.shared.pairing.PairingException
import ani.saikou.neo.shared.pairing.PrefsPairedTvStore
import ani.saikou.neo.shared.pairing.PrefsReportsFromTvsStore
import ani.saikou.neo.shared.pairing.TvForgotPhoneException
import ani.saikou.neo.shared.pairing.collectReportsFromTvs
import ani.saikou.neo.shared.pairing.reachTv
import ani.saikou.neo.shared.pairing.sendMalGrantToTv
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Debug builds only: tries to reach each of Your TVs over the saved keys (ADR 0044) and logs the result to logcat under
 * the tag "ReachTvs", so the link can be tested before any screen uses it. With the extra `reports`, it collects the
 * reports waiting on each TV instead (ADR 0063) and logs them with every report this phone has kept. With the extra
 * `mal`, it sends each TV a made-up MyAnimeList sign-in that lasts `malSeconds` (a day by default) and logs each TV's
 * answer (ADR 0082). Its tokens are fake, so MyAnimeList refuses them and the TV forgets it once it tries one.
 *
 * `adb shell am broadcast -n ani.saikou.neo.preview/ani.saikou.neo.ReachTvsReceiver [--ez reports true]
 * [--ez mal true [--el malSeconds 60]]`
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
                if (intent.getBooleanExtra("mal", false)) {
                    val now = System.currentTimeMillis() / 1_000
                    val expires = now + intent.getLongExtra("malSeconds", 86_400)
                    val account = MalAccount(MalProfile(1, "debug"), MalToken("debug-access", "debug-refresh", expires))
                    PrefsPairedTvStore(context).readTvs().forEach { tv ->
                        val outcome =
                            try {
                                sendMalGrantToTv(context, tv, account).name
                            } catch (e: PairingException) {
                                "couldn't be reached: ${e.message}"
                            }
                        Log.i(TAG, "MyAnimeList sign-in to ${tv.name}: $outcome")
                    }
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
