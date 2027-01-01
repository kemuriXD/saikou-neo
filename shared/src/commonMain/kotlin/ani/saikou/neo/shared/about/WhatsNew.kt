package ani.saikou.neo.shared.about

import ani.saikou.neo.shared.update.AppRelease
import ani.saikou.neo.shared.update.ReleaseChannel

/** A piece of a release's notes as What's new shows it. */
public sealed interface TextBlock {
    public val text: String

    public data class Heading(
        override val text: String,
    ) : TextBlock

    public data class Paragraph(
        override val text: String,
    ) : TextBlock

    public data class Bullet(
        override val text: String,
    ) : TextBlock
}

/**
 * The release that a [channel] build of [version] is. A preview without a release of its own shows the other preview's,
 * as alpha and beta carry the same changes at the same version.
 */
internal fun List<AppRelease>.releaseOf(
    version: String,
    channel: ReleaseChannel?,
): AppRelease? {
    val same = filter { it.version.toString() == version }
    return same.firstOrNull { it.channel == channel }
        ?: same.firstOrNull { channel?.isPreview != false && it.channel.isPreview }
}

private val Item = Regex("^[-*•]\\s+")
private val Commit = Regex("^\\[[0-9a-f]+]\\([^)]*\\):\\s+")
private val PullRequest = Regex("\\s+\\((\\[#\\d+]\\([^)]*\\)|#\\d+)\\)$")
private val Link = Regex("\\[([^]]*)]\\([^)]*\\)")

// The notes' own name for changes to both apps means nothing on a TV.
private val Names = mapOf("Shared" to "TV and phone")

/** A release's [notes] in pieces, without the links to commits and pull requests or the commit it was built from. */
public fun noteBlocks(notes: String): List<TextBlock> =
    notes.lines().map { it.trim() }.filterNot { it.isEmpty() || it.startsWith("Built from commit") }.map { line ->
        val item = Item.find(line)
        when {
            line.startsWith("#") -> {
                line.trimStart('#').trim().let { TextBlock.Heading(Names[it] ?: it) }
            }

            item != null -> {
                val change = line.removeRange(item.range).replace(Commit, "").replace(PullRequest, "")
                TextBlock.Bullet(change.replace(Link, "$1"))
            }

            else -> {
                TextBlock.Paragraph(line.replace(Link, "$1"))
            }
        }
    }
