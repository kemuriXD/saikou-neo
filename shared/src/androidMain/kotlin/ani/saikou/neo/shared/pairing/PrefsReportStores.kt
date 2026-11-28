package ani.saikou.neo.shared.pairing

import android.content.Context
import ani.saikou.neo.shared.log.AppLog
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Keeps the TV's waiting reports in the app's private storage (ADR 0063). Codes, dates and phone IDs only. */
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
            WaitingReport(json.getString("code"), json.getLong("sentAt"), List(ids.length()) { ids.getString(it) }.toSet())
        }

    private fun write(reports: List<WaitingReport>) {
        val array = JSONArray()
        reports.forEach {
            array.put(JSONObject().put("code", it.code).put("sentAt", it.sentAtEpochSeconds).put("phones", JSONArray(it.phoneIds.toList())))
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

/** Keeps the reports this phone collected from its TVs in the app's private storage (ADR 0063). */
public class PrefsReportsFromTvsStore(
    context: Context,
) : ReportsFromTvsStore {
    private val preferences = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    override fun read(): List<ReportFromTv> =
        synchronized(LOCK) {
            readArray(preferences.getString(REPORTS, null)) { json ->
                ReportFromTv(json.getString("code"), json.getLong("sentAt"), json.getString("tvId"), json.getString("tvName"))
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

/** Each object in the JSON array [saved] read by [item]. Unreadable storage reads as empty. */
private fun <T> readArray(
    saved: String?,
    item: (JSONObject) -> T,
): List<T> {
    if (saved == null) return emptyList()
    return try {
        val array = JSONArray(saved)
        List(array.length()) { item(array.getJSONObject(it)) }
    } catch (e: JSONException) {
        AppLog.w(TAG, "Unreadable saved reports, starting again", e)
        emptyList()
    }
}

private const val TAG = "Pairing"
