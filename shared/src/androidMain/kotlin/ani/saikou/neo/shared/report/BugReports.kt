package ani.saikou.neo.shared.report

import ani.saikou.neo.shared.crash.CrashContext
import ani.saikou.neo.shared.crash.CrashLogScrubber
import ani.saikou.neo.shared.crash.withoutSourceIds
import ani.saikou.neo.shared.log.AppLog
import ani.saikou.neo.shared.log.LogSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.GZIPOutputStream
import kotlin.io.encoding.Base64

/**
 * Sends bug reports the user asked to send. A report takes the device's details, the signed-in AniList user, what
 * [CrashContext] knows and both runs' logs, cleaned the way crash reports are, as well as what the user picked. A report
 * that's stored is added to [past], with when [clock] says it was sent.
 */
public class BugReports(
    private val sender: BugReportSender,
    private val scrubber: CrashLogScrubber,
    private val device: suspend () -> Map<String, String>,
    private val account: suspend () -> ReportAccount?,
    private val log: suspend () -> String = { AppLog.read(LogSession.Previous) + "\n" + AppLog.read(LogSession.Current) },
    private val past: PastReports? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** False in builds without Firebase, which can't send reports. */
    public val canSend: Boolean get() = sender.canSend

    /**
     * [category] is a lower-case word such as `playback`. [screenshot] is an image of the app, if there is one. [log]
     * gives other logs in place of the usual ones, as for a run that closed before the last one, or null for the usual.
     * [context] is what [CrashContext] knew on an earlier screen, such as the one before Settings, or null for now.
     */
    public suspend fun send(
        category: String,
        description: String,
        screenshot: ByteArray?,
        context: Map<String, String>? = null,
        screenshots: List<ByteArray> = emptyList(),
        log: suspend () -> String? = { null },
    ): SendResult {
        if (!sender.canSend) return SendResult.Unavailable
        val usualLog = this.log
        val secret = newReportSecret()
        val report =
            withContext(Dispatchers.IO) {
                buildBugReport(
                    category,
                    description,
                    device(),
                    context ?: CrashContext.snapshot(),
                    account(),
                    log() ?: usualLog(),
                    screenshot,
                    scrubber,
                    screenshots,
                    secretHash = reportSecretHash(secret),
                )
            }
        val result = sending("Bug report not sent") { sender.send(report) }
        if (result !is SendResult.Sent) return result
        remember(result.code, report)
        return result.copy(secret = secret)
    }

    /**
     * Adds [description] and [screenshots] to the report sent as [code], such as one sent from a TV (#255). [secret] is
     * the one the TV handed over with the code (#572).
     */
    public suspend fun sendDetails(
        code: String,
        secret: String,
        description: String,
        screenshots: List<ByteArray>,
    ): SendResult {
        if (!sender.canSend) return SendResult.Unavailable
        return sending("Report details not sent") { sender.sendDetails(buildReportDetails(code, secret, description, screenshots)) }
    }

    private suspend fun sending(
        failed: String,
        send: suspend () -> SendResult,
    ): SendResult =
        try {
            send()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, failed, e)
            SendResult.Failed
        }

    // The report went, so a list that can't be written only loses its entry.
    private suspend fun remember(
        code: String,
        report: BugReport,
    ) {
        try {
            past?.add(PastReport(code, clock(), report.category, report.context["screen"]))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Sent report not added to past reports", e)
        }
    }

    /** The device details and account a report would take now, for the user to see before sending. */
    public suspend fun preview(): ReportPreview = withContext(Dispatchers.IO) { ReportPreview(device(), account()) }

    private companion object {
        const val TAG = "Report"
    }
}

internal const val EARLIER_LINES_DROPPED = "[earlier lines dropped]"

private const val SOURCES = "Sources"

// A stored log line: time, level, tag and message.
private val lineShape = Regex("""(\S+ [IWE] )([A-Za-z]+): (.*)""")

/**
 * Builds a report within [BugReportLimits]. Log lines are cleaned by [scrubber], as for crash reports, and gzipped.
 * When the log is too big its oldest lines go. A screenshot over the cap is left out, and other text is cut short. A
 * report takes the app's [screenshot] or the user's [screenshots] from the phone, not both.
 */
public fun buildBugReport(
    category: String,
    description: String,
    device: Map<String, String>,
    context: Map<String, String>,
    account: ReportAccount?,
    log: String,
    screenshot: ByteArray?,
    scrubber: CrashLogScrubber,
    screenshots: List<ByteArray> = emptyList(),
    secretHash: ByteArray? = null,
): BugReport {
    require(BugReportLimits.CATEGORY.matches(category)) { "Not a report category: $category" }
    require(screenshot == null || screenshots.isEmpty()) { "A report takes one kind of screenshot" }
    val lines =
        log
            .lineSequence()
            .filter { it.isNotBlank() }
            .map { clean(it, scrubber) }
            .toList()
    return BugReport(
        category = category,
        description = description.take(BugReportLimits.DESCRIPTION_CHARS),
        device = device.only(BugReportLimits.DEVICE_KEYS),
        context = context.only(BugReportLimits.CONTEXT_KEYS),
        account = account?.let { ReportAccount(it.id.take(BugReportLimits.VALUE_CHARS), it.name.take(BugReportLimits.VALUE_CHARS)) },
        log = compress(lines),
        screenshot = screenshot?.takeIf { it.size <= BugReportLimits.SCREENSHOT_BYTES },
        screenshots = screenshots.photos(),
        secretHash = secretHash,
    )
}

private val secrets = SecureRandom()

/** A new report secret: 32 random bytes in URL-safe Base64 without padding, matching [REPORT_SECRET]. */
internal fun newReportSecret(): String {
    val bytes = ByteArray(SECRET_BYTES).also(secrets::nextBytes)
    return Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode(bytes)
}

/** The SHA-256 of [secret]'s UTF-8 bytes, as the Firestore rules work it out with `hashing.sha256`. */
internal fun reportSecretHash(secret: String): ByteArray = MessageDigest.getInstance("SHA-256").digest(secret.encodeToByteArray())

private const val SECRET_BYTES = 32

private fun Map<String, String>.only(keys: Set<String>): Map<String, String> =
    filterKeys { it in keys }.mapValues { it.value.take(BugReportLimits.VALUE_CHARS) }

// Only the message is cleaned, so the time stays readable. The source store's lines lose source IDs too, as do lines
// that aren't a log line's start, such as the rest of a message that ran over lines, since they could be its.
private fun clean(
    line: String,
    scrubber: CrashLogScrubber,
): String {
    val match = lineShape.matchEntire(line) ?: return scrubber.scrub(withoutSourceIds(line))
    val (head, tag, message) = match.destructured
    val text = if (tag == SOURCES) withoutSourceIds(message) else message
    return "$head$tag: ${scrubber.scrub(text)}"
}

/** Gzips the newest lines that fit in [BugReportLimits.LOG_BYTES]. A line is at most a few KB, so one always fits. */
private fun compress(lines: List<String>): ByteArray {
    var start = 0
    while (true) {
        val kept = lines.subList(start, lines.size)
        val text =
            buildString {
                if (start > 0) append(EARLIER_LINES_DROPPED).append('\n')
                kept.forEach { append(it).append('\n') }
            }
        val bytes = gzip(text)
        if (bytes.size <= BugReportLimits.LOG_BYTES || kept.size <= 1) return bytes
        // Keep about as many lines as should fit, with some room, and always drop at least one.
        val fits = (kept.size.toLong() * BugReportLimits.LOG_BYTES * 9 / 10 / bytes.size).toInt()
        start += (kept.size - fits).coerceAtLeast(1)
    }
}

private fun gzip(text: String): ByteArray {
    val out = ByteArrayOutputStream()
    GZIPOutputStream(out).use { it.write(text.toByteArray()) }
    return out.toByteArray()
}
