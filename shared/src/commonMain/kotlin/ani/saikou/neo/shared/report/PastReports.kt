package ani.saikou.neo.shared.report

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import okio.Path.Companion.toPath

private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

/** Firebase deletes a report this long after it's sent (ADR 0060). */
private const val KEPT_MILLIS = 89 * DAY_MILLIS

/** How long an expired report stays on the list. */
private const val SHOWN_EXPIRED_MILLIS = 30 * DAY_MILLIS

/**
 * A report sent from this device: its [code], when it was sent, its [category] id and the [screen] it came from, if
 * known. Notes, screenshots and logs aren't kept.
 */
public data class PastReport(
    val code: String,
    val sentAt: Long,
    val category: String,
    val screen: String?,
)

public enum class PastReportStatus { SENT, EXPIRED }

/** Sent while Firebase still has it, then expired. A report dated after [now], as when the clock went back, is sent. */
public fun PastReport.status(now: Long): PastReportStatus =
    if (now - sentAt < KEPT_MILLIS) PastReportStatus.SENT else PastReportStatus.EXPIRED

/** The reports to show at [now], newest first, without those expired for 30 days. */
public fun List<PastReport>.shown(now: Long): List<PastReport> =
    filter { now - it.sentAt < KEPT_MILLIS + SHOWN_EXPIRED_MILLIS }.sortedByDescending { it.sentAt }

/** [report] added to these, replacing one with the same code, without those no longer shown at [now]. */
internal fun List<PastReport>.withNewest(
    report: PastReport,
    now: Long,
): List<PastReport> = (filterNot { it.code == report.code } + report).shown(now)

/** The past reports sent from this device. */
public interface PastReports {
    /** Everything kept, in no set order. [shown] picks what to show. */
    public val reports: Flow<List<PastReport>>

    public suspend fun add(report: PastReport)

    /** Takes the report with [code] off the list. The report itself stays in Firebase until it expires. */
    public suspend fun delete(code: String)

    /** Takes every report off the list on this device. */
    public suspend fun clear()
}

// Codes, categories and screen names never hold a tab or a line break.
private const val FIELDS = "\t"
private const val LINES = "\n"
private val Reports = stringPreferencesKey("past_reports")

internal fun encodePastReports(reports: List<PastReport>): String =
    reports.joinToString(LINES) { listOf(it.code, it.sentAt.toString(), it.category, it.screen.orEmpty()).joinToString(FIELDS) }

/** Reads what [encodePastReports] wrote. A line it can't read is skipped. */
internal fun decodePastReports(text: String): List<PastReport> =
    text.split(LINES).mapNotNull { line ->
        val fields = line.split(FIELDS)
        val sentAt = fields.getOrNull(1)?.toLongOrNull()
        if (fields.size != 4 || sentAt == null || fields[0].isEmpty()) {
            null
        } else {
            PastReport(fields[0], sentAt, fields[2], fields[3].ifEmpty { null })
        }
    }

/**
 * Keeps [PastReports] in a file, as recent searches are kept. Only one store may have a file open at a time, so the app
 * makes one and shares it. [clock] says when it is, so adding a report lets go of those no longer shown.
 */
public class PastReportsStore private constructor(
    private val dataStore: DataStore<Preferences>,
    private val clock: () -> Long,
) : PastReports {
    override val reports: Flow<List<PastReport>> = dataStore.data.map { it.reports() }

    override suspend fun add(report: PastReport) {
        dataStore.edit { saved -> saved[Reports] = encodePastReports(saved.reports().withNewest(report, clock())) }
    }

    override suspend fun delete(code: String) {
        dataStore.edit { saved -> saved[Reports] = encodePastReports(saved.reports().filterNot { it.code == code }) }
    }

    override suspend fun clear() {
        dataStore.edit { it.remove(Reports) }
    }

    public companion object {
        /** A store kept in the file at [path], which reads and writes in [scope] until that ends. */
        public fun at(
            path: String,
            scope: CoroutineScope,
            clock: () -> Long,
        ): PastReportsStore = PastReportsStore(PreferenceDataStoreFactory.createWithPath(scope = scope) { path.toPath() }, clock)
    }
}

private fun Preferences.reports(): List<PastReport> = this[Reports]?.let(::decodePastReports).orEmpty()
