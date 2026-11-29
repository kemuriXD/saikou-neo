package ani.saikou.neo.shared.report

import kotlin.random.Random

/** The AniList user a report came from. */
public data class ReportAccount(
    val id: String,
    val name: String,
)

/**
 * A bug report ready to send, already cleaned and cut to [BugReportLimits]. [log] is the gzipped log and [screenshot]
 * an image of the app, if there's one under the cap. A report from the phone carries the user's [screenshots] instead.
 * [secretHash] is the SHA-256 of the report's secret, which details added on a phone must match (#572, ADR 0065).
 */
public class BugReport(
    public val category: String,
    public val description: String,
    public val device: Map<String, String>,
    public val context: Map<String, String>,
    public val account: ReportAccount?,
    public val log: ByteArray,
    public val screenshot: ByteArray?,
    public val screenshots: List<ByteArray> = emptyList(),
    public val secretHash: ByteArray? = null,
) {
    /** Roughly what the report takes up stored, counted the way Firestore counts a document, plus some room. */
    public fun sizeBytes(): Int {
        fun text(value: String) = value.encodeToByteArray().size + 1

        fun map(values: Map<String, String>) = values.entries.sumOf { text(it.key) + text(it.value) }
        return OVERHEAD + text(category) + text(description) + map(device) + map(context) +
            (account?.let { text(it.id) + text(it.name) } ?: 0) + log.size + (screenshot?.size ?: 0) +
            screenshots.sumOf { it.size } + (secretHash?.size ?: 0)
    }

    private companion object {
        // The document's name, field names, timestamps and the user ID, with plenty to spare.
        const val OVERHEAD = 1_024
    }
}

/** What a report may hold. The Firestore rules check the same limits. */
public object BugReportLimits {
    /** Firestore allows 1 MiB a document. */
    public const val REPORT_BYTES: Int = 1_000_000
    public const val LOG_BYTES: Int = 256 * 1024
    public const val SCREENSHOT_BYTES: Int = 600 * 1024

    /** Screenshots the user adds on the phone: at most [SCREENSHOTS], each under [PHOTO_BYTES], so three and the log fit. */
    public const val SCREENSHOTS: Int = 3
    public const val PHOTO_BYTES: Int = 220 * 1024
    public const val DESCRIPTION_CHARS: Int = 2_000
    public const val VALUE_CHARS: Int = 100

    public val DEVICE_KEYS: Set<String> =
        setOf(
            "version",
            "channel",
            "ui",
            "model",
            "manufacturer",
            "android",
            "network",
            "memory_total_mb",
            "memory_low",
            "storage_free_mb",
        )

    /** The keys [ani.saikou.neo.shared.crash.CrashContext] sets. */
    public val CONTEXT_KEYS: Set<String> = setOf("screen", "anime_id", "episode", "extension", "extension_version")

    public val CATEGORY: Regex = Regex("[a-z_]{1,32}")
}

/** A report's code is `SN-` and five letters and digits without 0, 1, I, L, O and U. */
public val REPORT_CODE: Regex = Regex("SN-[23456789ABCDEFGHJKMNPQRSTVWXYZ]{5}")

/**
 * A report's secret: 32 random bytes in URL-safe Base64 without padding. Only its hash is stored with the report, and
 * only the phones the TV handed the report to get the secret itself (#572, ADR 0065).
 */
public val REPORT_SECRET: Regex = Regex("[A-Za-z0-9_-]{43}")

/**
 * What the user adds on the phone to a report sent from the TV (#255): what happened and their screenshots, stored with
 * the report's [code]. [secret] is the one the TV handed over with the code, which the rules check against the report's
 * hash. Nothing else goes with it.
 */
public class ReportDetails(
    public val code: String,
    public val secret: String,
    public val description: String,
    public val screenshots: List<ByteArray>,
)

/** [ReportDetails] cut to [BugReportLimits]: the description to its length, and screenshots over the cap left out. */
public fun buildReportDetails(
    code: String,
    secret: String,
    description: String,
    screenshots: List<ByteArray>,
): ReportDetails {
    require(REPORT_CODE.matches(code)) { "Not a report code" }
    require(REPORT_SECRET.matches(secret)) { "Not a report secret" }
    return ReportDetails(code, secret, description.take(BugReportLimits.DESCRIPTION_CHARS), screenshots.photos())
}

/** The first [BugReportLimits.SCREENSHOTS] screenshots under [BugReportLimits.PHOTO_BYTES]. */
internal fun List<ByteArray>.photos(): List<ByteArray> = filter { it.size <= BugReportLimits.PHOTO_BYTES }.take(BugReportLimits.SCREENSHOTS)

/** What a report would hold besides the log and what the user picks, shown before it's sent. */
public data class ReportPreview(
    val device: Map<String, String>,
    val account: ReportAccount?,
)

/** What sending a report came to. */
public sealed interface SendResult {
    /**
     * Stored. [code] is what the user can quote, such as `SN-4K7QX`. A new report also gives its [secret], which only goes
     * to the phones it's handed to, so only they can add details to it.
     */
    public data class Sent(
        val code: String,
        val secret: String? = null,
    ) : SendResult {
        // The secret stays out of anything that prints this.
        override fun toString(): String = "Sent(code=$code)"
    }

    /** Turned down because this install has to wait, as [wait] says. Trying again now won't help. */
    public data class Wait(
        val wait: ReportWait,
    ) : SendResult

    /** This build has nowhere to send reports. */
    public data object Unavailable : SendResult

    /** Not sent, as Firebase turned it down or couldn't be reached. Trying later may work. */
    public data object Failed : SendResult
}

/** Where bug reports go. The app has nowhere to send them unless a build adds a sender. */
public interface BugReportSender {
    /** False when this build can't send reports at all. */
    public val canSend: Boolean

    public suspend fun send(report: BugReport): SendResult

    /** Stores [details] with the report they're for. A build that can't send reports can't add them either. */
    public suspend fun sendDetails(details: ReportDetails): SendResult = SendResult.Unavailable
}

/** A build without Firebase: reports can't be sent. */
public object NoBugReportSender : BugReportSender {
    override val canSend: Boolean = false

    override suspend fun send(report: BugReport): SendResult = SendResult.Unavailable
}

// No 0, 1, I, L, O or U, which are easy to misread or mistype.
private const val CODE_LETTERS = "23456789ABCDEFGHJKMNPQRSTVWXYZ"

/**
 * A new report code, such as `SN-4K7QX`. It also names the stored report. A code is never given out twice, even after
 * its report is deleted, so there are five characters to keep clashes rare as used codes pile up.
 */
public fun newReportCode(random: Random = Random.Default): String =
    "SN-" + (1..5).map { CODE_LETTERS[random.nextInt(CODE_LETTERS.length)] }.joinToString("")
