package ani.saikou.neo.shared.report

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GitHubIssueTest {
    private fun query(url: String): Map<String, String> =
        url.substringAfter('?').split('&').associate { part ->
            part.substringBefore('=') to percentDecode(part.substringAfter('='))
        }

    // Enough of a decoder for the test: %XX bytes, read as UTF-8.
    private fun percentDecode(text: String): String {
        val bytes = mutableListOf<Byte>()
        var i = 0
        while (i < text.length) {
            if (text[i] == '%') {
                bytes += text.substring(i + 1, i + 3).toInt(16).toByte()
                i += 3
            } else {
                bytes += text[i].code.toByte()
                i++
            }
        }
        return bytes.toByteArray().decodeToString()
    }

    @Test
    fun itOpensTheBugFormOnTheAppsRepository() {
        val url = gitHubIssueUrl("SN-4K7QX", "Froze")

        assertTrue(url.startsWith("https://github.com/kemuriXD/saikou-neo/issues/new?"), url)
        assertEquals("bug.yml", query(url)["template"])
    }

    @Test
    fun itHoldsTheDescriptionAndTheCodeAndNothingElse() {
        val fields = query(gitHubIssueUrl("SN-4K7QX", "Froze after the opening"))

        assertEquals(setOf("template", "title", "what", "extra"), fields.keys)
        assertEquals("Bug report SN-4K7QX", fields["title"])
        assertEquals("Froze after the opening", fields["what"])
        assertEquals("Report code: SN-4K7QX", fields["extra"])
    }

    @Test
    fun textIsEncodedSoItCantAddFields() {
        val description = "a&title=x b#c?d=é\n日本"

        val url = gitHubIssueUrl("SN-4K7QX", description)

        assertEquals(description, query(url)["what"])
        assertTrue(url.none { it == ' ' || it == '#' || it == '\n' }, url)
    }

    @Test
    fun aLongDescriptionIsCutSoTheLinkStaysShort() {
        val url = gitHubIssueUrl("SN-4K7QX", "日本".repeat(1_000))

        assertTrue(url.length <= MAX_ISSUE_URL, "${url.length}")
        assertTrue(query(url).getValue("what").startsWith("日本日本"))
        assertEquals("Report code: SN-4K7QX", query(url)["extra"])
    }

    @Test
    fun anEmptyDescriptionStillGivesTheCode() {
        val fields = query(gitHubIssueUrl("SN-4K7QX", "  "))

        assertEquals("", fields["what"])
        assertEquals("Report code: SN-4K7QX", fields["extra"])
    }
}
