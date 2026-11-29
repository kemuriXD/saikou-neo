package ani.saikou.neo.shared.pairing

import android.content.Context
import ani.saikou.neo.shared.log.AppLog
import ani.saikou.neo.shared.report.REPORT_SECRET
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * Keeps the TV's waiting reports in the app's private storage (ADR 0063): codes, their secrets (ADR 0065), dates and
 * phone IDs. One saved without a secret is left out, as no phone could add details to it.
 */
public class PrefsWaitingReportStore(
    context: Context,
) : WaitingReportStore {
    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    // One lock for every instance: they all share the same file.
    override fun update(change: (List<WaitingReport>) -> List<WaitingReport>): List<WaitingReport> =
        synchronized(LOCK) {
            val before = read()
            val after = change(before)
            if (after != before) write(after)
            after
        }

    private fun read(): List<WaitingReport> =
        readArray(preferences.getString(REPORTS, null)) { json ->
            val ids = json.getJSONArray("phones")
            json.secret()?.let { secret ->
                WaitingReport(json.getString("code"), secret, json.getLong("sentAt"), List(ids.length()) { ids.getString(it) }.toSet())
            }
        }

    private fun write(reports: List<WaitingReport>) {
        val array = JSONArray()
        reports.forEach {
            array.put(
                JSONObject()
                    .put("code", it.code)
                    .put("secret", it.secret)
                    .put("sentAt", it.sentAtEpochSeconds)
                    .put("phones", JSONArray(it.phoneIds.toList())),
            )
        }
        // Not saved, so Finish it on your phone isn't shown for a code that isn't waiting.
        check(preferences.edit().putString(REPORTS, array.toString()).commit()) { "Couldn't save the waiting reports" }
    }

    private companion object {
        const val FILE = "waiting_reports"
        const val REPORTS = "reports"
        val LOCK = Any()
    }
}

/**
 * Keeps the reports this phone collected from its TVs, with their secrets, in the app's private storage (ADR 0063,
 * ADR 0065). One saved without a secret is left out, as details couldn't be added to it.
 */
public class PrefsReportsFromTvsStore(
    context: Context,
) : ReportsFromTvsStore {
    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun read(): List<ReportFromTv> =
        synchronized(LOCK) {
            readArray(preferences.getString(REPORTS, null)) { json ->
                json.secret()?.let { secret ->
                    ReportFromTv(json.getString("code"), secret, json.getLong("sentAt"), json.getString("tvId"), json.getString("tvName"))
                }
            }
        }

    override fun add(reports: List<ReportFromTv>): Unit = synchronized(LOCK) { write(read().withAdded(reports)) }

    override fun remove(code: String): Unit = synchronized(LOCK) { write(read().filterNot { it.code == code }) }

    private fun write(reports: List<ReportFromTv>) {
        val array = JSONArray()
        reports.forEach {
            array.put(
                JSONObject()
                    .put("code", it.code)
                    .put("secret", it.secret)
                    .put("sentAt", it.sentAtEpochSeconds)
                    .put("tvId", it.tvId)
                    .put("tvName", it.tvName),
            )
        }
        // commit, not apply: the TV is told these were saved straight after.
        check(preferences.edit().putString(REPORTS, array.toString()).commit()) { "Couldn't save reports from the TV" }
    }

    private companion object {
        const val FILE = "reports_from_tvs"
        const val REPORTS = "reports"
        val LOCK = Any()
    }
}

/** A saved report's secret, or null if it has none of the right shape. */
private fun JSONObject.secret(): String? = optString("secret").takeIf(REPORT_SECRET::matches)

/** Each object in the JSON array [saved] read by [item], leaving out any it gives null for. Unreadable storage reads as empty. */
private fun <T : Any> readArray(
    saved: String?,
    item: (JSONObject) -> T?,
): List<T> {
    if (saved == null) return emptyList()
    return try {
        val array = JSONArray(saved)
        List(array.length()) { item(array.getJSONObject(it)) }.filterNotNull()
    } catch (e: JSONException) {
        // Not the exception: its message can quote the saved JSON, secrets and all.
        AppLog.w(TAG, "Unreadable saved reports (${e.javaClass.simpleName}), starting again")
        emptyList()
    }
}

private const val TAG = "Pairing"
