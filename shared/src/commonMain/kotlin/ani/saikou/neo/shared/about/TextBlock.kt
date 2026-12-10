package ani.saikou.neo.shared.about

/** A piece of a document as About shows it: a heading, a paragraph, or an item in a list. */
public sealed interface TextBlock {
    public val text: String

    public data class Heading(
        override val text: String,
        val level: Int,
    ) : TextBlock

    public data class Paragraph(
        override val text: String,
    ) : TextBlock

    public data class Bullet(
        override val text: String,
    ) : TextBlock
}

private val Heading = Regex("^(#{1,6})\\s+(.*)$")
private val ListItem = Regex("^[-*]\\s+(.*)$")
private val TableRule = Regex("^\\|[\\s|:-]+\\|$")
private val Link = Regex("\\[([^]]*)]\\([^)]*\\)")
private val Bold = Regex("\\*\\*(.+?)\\*\\*")
private val Code = Regex("`([^`]*)`")

/**
 * Splits [text] into blocks, joining wrapped lines. In [markdown], headings, lists and table rows are read as such and
 * links, bold and code show as their plain text. A table's header row and rule are left out.
 */
public fun documentBlocks(
    text: String,
    markdown: Boolean,
): List<TextBlock> {
    val blocks = mutableListOf<TextBlock>()
    var lines = mutableListOf<String>()
    var bullet = false

    fun flush() {
        if (lines.isNotEmpty()) {
            val joined = lines.joinToString(" ").let { if (markdown) plain(it) else it }
            blocks += if (bullet) TextBlock.Bullet(joined) else TextBlock.Paragraph(joined)
        }
        lines = mutableListOf()
        bullet = false
    }
    var tableHeader = false
    text.lines().forEach { raw ->
        val line = raw.trim()
        val heading = Heading.find(line)
        val item = ListItem.find(line)
        when {
            line.isEmpty() -> {
                flush()
                tableHeader = false
            }

            !markdown -> {
                lines += line
            }

            heading != null -> {
                flush()
                blocks += TextBlock.Heading(plain(heading.groupValues[2]), heading.groupValues[1].length)
            }

            line.startsWith("|") -> {
                flush()
                if (TableRule.matches(line)) return@forEach
                // The first row of a table names its columns.
                if (!tableHeader) {
                    tableHeader = true
                    return@forEach
                }
                val cells = line.trim('|').split('|').map { plain(it.trim()) }
                blocks += TextBlock.Bullet(cells.joinToString(" · "))
            }

            item != null -> {
                flush()
                bullet = true
                lines += item.groupValues[1]
            }

            else -> {
                lines += line
            }
        }
    }
    flush()
    return blocks
}

private fun plain(text: String) =
    text
        .replace(Link, "$1")
        .replace(Bold, "$1")
        .replace(Code, "$1")
