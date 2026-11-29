package ani.saikou.neo.shared.pairing

/**
 * A sent report's [code] and [secret], waiting on the TV for the paired phones in [phoneIds] to collect them (ADR 0063,
 * ADR 0065).
 */
public data class WaitingReport(
    val code: String,
    val secret: String,
    val sentAtEpochSeconds: Long,
    val phoneIds: Set<String>,
) {
    override fun toString(): String = "WaitingReport(code=$code, sentAt=$sentAtEpochSeconds, phones=${phoneIds.size})"
}

/** Where the TV keeps waiting reports. Calls block, so make them off the main thread. */
public interface WaitingReportStore {
    /** Reads the list, applies [change] and saves the result as one step, then gives the result. */
    public fun update(change: (List<WaitingReport>) -> List<WaitingReport>): List<WaitingReport>
}

/**
 * Add details on my phone (#560, ADR 0063): keeps a report's code on the TV until each phone paired at the time
 * collects it over the link from ADR 0044. A code waits 7 days at most, and only the 10 newest wait. A phone removed
 * from Paired phones loses what was waiting for it. [now] gives epoch seconds. Calls block.
 */
public class ReportsForPhones(
    private val store: WaitingReportStore,
    private val phones: PairedPhoneStore,
    private val now: () -> Long,
) {
    /** Keeps [code] and its [secret] for every paired phone and gives those phones. None means nothing was kept. */
    public fun keep(
        code: String,
        secret: String,
    ): List<PairedPhone> {
        val paired = phones.readPhones()
        if (paired.isEmpty()) return emptyList()
        val report = WaitingReport(code, secret, now(), paired.map { it.id }.toSet())
        store.update { waiting -> tidy((waiting.filterNot { it.code == code } + report).takeLast(MAX_WAITING)) }
        return paired
    }

    /** What waits for the phone with [phoneId], oldest first. */
    public fun waitingFor(phoneId: String): List<WaitingReport> = store.update(::tidy).filter { phoneId in it.phoneIds }

    /** The phone with [phoneId] saved [codes], so they stop waiting for it. */
    public fun collected(
        phoneId: String,
        codes: Collection<String>,
    ) {
        store.update { waiting ->
            tidy(waiting.map { if (it.code in codes) it.copy(phoneIds = it.phoneIds - phoneId) else it })
        }
    }

    /** Without expired codes, phones no longer paired, and codes no phone is waiting for. */
    private fun tidy(waiting: List<WaitingReport>): List<WaitingReport> {
        val paired = phones.readPhones().map { it.id }.toSet()
        val at = now()
        // A clock that went back keeps the code: TVs often have the wrong time.
        return waiting
            .filter { at - it.sentAtEpochSeconds < KEPT_SECONDS }
            .map { it.copy(phoneIds = it.phoneIds intersect paired) }
            .filter { it.phoneIds.isNotEmpty() }
    }

    private companion object {
        const val MAX_WAITING = 10
        const val KEPT_SECONDS = 7 * 24 * 60 * 60L
    }
}

/**
 * A report sent from one of Your TVs, collected by this phone so it can be finished here (#255, ADR 0063). [secret] lets
 * this phone add details to it (ADR 0065).
 */
public data class ReportFromTv(
    val code: String,
    val secret: String,
    val sentAtEpochSeconds: Long,
    val tvId: String,
    val tvName: String,
) {
    override fun toString(): String = "ReportFromTv(code=$code, sentAt=$sentAtEpochSeconds, tvId=$tvId, tvName=$tvName)"
}

/** Where the phone keeps reports collected from its TVs. Calls block, so make them off the main thread. */
public interface ReportsFromTvsStore {
    /** Newest last. */
    public fun read(): List<ReportFromTv>

    /** Adds [reports], replacing any with the same code, and keeps the newest [MAX_REPORTS_FROM_TVS]. */
    public fun add(reports: List<ReportFromTv>)

    /** Takes the report with [code] off the list, once finished or dismissed. */
    public fun remove(code: String)
}

/** The most reports from TVs the phone keeps. */
public const val MAX_REPORTS_FROM_TVS: Int = 20

/** [reports] added to these as [ReportsFromTvsStore.add] describes. */
public fun List<ReportFromTv>.withAdded(reports: List<ReportFromTv>): List<ReportFromTv> {
    val codes = reports.map { it.code }.toSet()
    return (filterNot { it.code in codes } + reports).takeLast(MAX_REPORTS_FROM_TVS)
}
