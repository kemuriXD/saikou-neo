package ani.saikou.neo.shared.report

private const val NEW_ISSUE = "https://github.com/kemuriXD/saikou-neo/issues/new"

/** Browsers and GitHub take much longer links, but a short one opens everywhere. */
internal const val MAX_ISSUE_URL: Int = 6_000

/**
 * Open on GitHub (#255): a link to a new issue on the bug form, filled in with what the user wrote, the [build] and
 * device, and the report [code], never logs (ADR 0059). The user signs in and submits it in the browser, so the app
 * needs no GitHub token. A long [description] is cut so the link stays under [MAX_ISSUE_URL].
 */
public fun gitHubIssueUrl(
    code: String,
    description: String,
    build: String = "",
): String {
    val start = "$NEW_ISSUE?template=bug.yml&title=${encode("Bug report $code")}&what="
    val end = "&build=${encode(build.take(BUILD_CHARS))}&extra=${encode("Report code: $code")}"
    val room = MAX_ISSUE_URL - start.length - end.length
    val what = StringBuilder()
    var used = 0
    var i = 0
    val text = description.trim()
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

private const val BUILD_CHARS = 200

/** Build and device for the issue form, such as "0.0.1-alpha, Nothing A001, Android 16 (36)", from a report's device. */
public fun reportBuild(device: Map<String, String>): String =
    listOf(
        device["version"],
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
