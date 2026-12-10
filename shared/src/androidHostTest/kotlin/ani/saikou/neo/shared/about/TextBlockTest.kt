package ani.saikou.neo.shared.about

import kotlin.test.Test
import kotlin.test.assertEquals

class TextBlockTest {
    @Test
    fun markdownHeadingsKeepTheirLevel() {
        assertEquals(
            listOf(TextBlock.Heading("Notices", 1), TextBlock.Heading("Fonts", 2)),
            documentBlocks("# Notices\n\n## Fonts\n", markdown = true),
        )
    }

    @Test
    fun wrappedLinesJoinIntoOneParagraph() {
        assertEquals(
            listOf(TextBlock.Paragraph("One line and the next."), TextBlock.Paragraph("Another.")),
            documentBlocks("One line\nand the next.\n\nAnother.", markdown = true),
        )
    }

    @Test
    fun listItemsAreBulletsWithTheirWrappedLines() {
        assertEquals(
            listOf(TextBlock.Bullet("Your token, which stays here."), TextBlock.Bullet("Your settings.")),
            documentBlocks("- Your token,\n  which stays here.\n- Your settings.", markdown = true),
        )
    }

    @Test
    fun linksBoldAndCodeShowAsPlainText() {
        assertEquals(
            listOf(TextBlock.Paragraph("Licensed under GPL-3.0, see the files under legal/.")),
            documentBlocks("Licensed under [GPL-3.0](LICENSE), see **the files** under `legal/`.", markdown = true),
        )
    }

    @Test
    fun tableRowsBecomeBulletsWithoutTheHeaderOrRule() {
        val table =
            """
            | Font | Authors | Licence |
            | --- | --- | --- |
            | Space Grotesk | Its authors | [SIL OFL 1.1](licenses/x.txt) |
            """.trimIndent()

        assertEquals(listOf(TextBlock.Bullet("Space Grotesk · Its authors · SIL OFL 1.1")), documentBlocks(table, markdown = true))
    }

    @Test
    fun plainTextKeepsHashesAndDashes() {
        assertEquals(
            listOf(TextBlock.Paragraph("# not a heading - nor a list")),
            documentBlocks("   # not a heading\n   - nor a list", markdown = false),
        )
    }
}
