package ani.saikou.neo.shared.report

private const val NEW_ISSUE = "https://github.com/kemuriXD/saikou-neo/issues/new"

/** Browsers and GitHub take much longer links, but a short one opens everywhere. */
internal const val MAX_ISSUE_URL: Int = 6_000

/** Which kind of device a report came from, as the App report form names it. */
public enum class ReportDevice(
    internal val label: String,
) {
    TV("TV"),
    PHONE("Phone"),
}

/**
 * Open on GitHub (#255, #575): a link to a new issue on the App report form, filled in with what the user wrote, the
 * [category] and [device], the [build] and the report [code], never logs (ADR 0059). The title is the category and the
 * first words of the description, so the reports queue reads at a glance (ADR 0066). The user signs in and submits it
 * in the browser, so the app needs no GitHub token. A long [description] is cut so the link stays under
 * [MAX_ISSUE_URL]. A report from a TV that the phone finishes has no [category], because the phone never saw it.
 */
public fun gitHubIssueUrl(
    code: String,
    description: String,
    build: String,
    category: ReportCategory?,
    device: ReportDevice,
): String {
    val text = description.trim()
    val name = category?.let(CATEGORY_NAMES::getValue)
    val kind = name ?: device.label
    val title = issueTitle(text)?.let { "${name ?: "$kind report"}: $it" } ?: "$kind report $code"
    val start = "$NEW_ISSUE?template=app-report.yml&title=${encode(title)}&what="
    val end =
        "&category=${encode(name.orEmpty())}&device=${encode(device.label)}" +
            "&build=${encode(build.take(BUILD_CHARS))}&code=${encode(code)}"
    val room = MAX_ISSUE_URL - start.length - end.length
    val what = StringBuilder()
    var used = 0
    var i = 0
    while (i < text.length) {
        // A surrogate pair stays whole, so a cut never leaves half a character.
        val next = if (text[i].isHighSurrogate() && i + 1 < text.length) 2 else 1
        val piece = encode(text.substring(i, i + next))
        if (used + piece.length > room) break
        what.append(piece)
        used += piece.length
        i += next
    }
    return start + what + end
}

/** Category names as the form and the `report:` labels use them, in English like the rest of the repository. */
private val CATEGORY_NAMES: Map<ReportCategory, String> =
    mapOf(
        ReportCategory.PLAYBACK to "Playback",
        ReportCategory.MATCHING to "Matching",
        ReportCategory.SYNC to "Sync",
        ReportCategory.SOURCE to "Source",
        ReportCategory.DISPLAY to "Display",
        ReportCategory.OTHER to "Other",
    )

private const val TITLE_WORDS = 8
private const val TITLE_CHARS = 60
private val WHITESPACE = Regex("""\s+""")

/** The first words of the first line of [text], or null when there are none. */
private fun issueTitle(text: String): String? {
    val words =
        text
            .lineSequence()
            .firstOrNull { it.isNotBlank() }
            ?.trim()
            ?.split(WHITESPACE) ?: return null
    var title = words.take(TITLE_WORDS).joinToString(" ")
    var cut = words.size > TITLE_WORDS
    if (title.length > TITLE_CHARS) {
        val end = if (title[TITLE_CHARS - 1].isHighSurrogate()) TITLE_CHARS - 1 else TITLE_CHARS
        title = title.take(end).trimEnd()
        cut = true
    }
    return if (cut) "$title…" else title
}

private const val BUILD_CHARS = 200

/**
 * The app version and channel, such as "0.1.0 alpha", from a report's device. The version doesn't name the channel
 * (ADR 0069), but reports from older builds, such as "0.0.1-alpha", already do.
 */
public fun reportVersion(device: Map<String, String>): String {
    val version = device["version"].orEmpty()
    val channel = device["channel"]?.takeUnless { version.contains(it, ignoreCase = true) }
    return listOf(version, channel).filterNot { it.isNullOrBlank() }.joinToString(" ")
}

/** Build and device for the issue form, such as "0.1.0 alpha, Nothing A001, Android 16 (36)", from a report's device. */
public fun reportBuild(device: Map<String, String>): String =
    listOf(
        reportVersion(device),
        listOfNotNull(device["manufacturer"], device["model"]).joinToString(" "),
        device["android"]?.let { "Android $it" },
    ).filterNot { it.isNullOrBlank() }.joinToString(", ")

private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_.~"

/** Percent-encodes [text] as UTF-8, leaving only unreserved characters as they are. */
private fun encode(text: String): String =
    buildString {
        text.encodeToByteArray().forEach { byte ->
            val char = (byte.toInt() and 0xFF).toChar()
            if (char in UNRESERVED) {
                append(char)
            } else {
                append('%').append(HEX[(byte.toInt() shr 4) and 0xF]).append(HEX[byte.toInt() and 0xF])
            }
        }
    }

private const val HEX = "0123456789ABCDEF"
