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

    private fun phone(
        description: String,
        category: ReportCategory? = ReportCategory.PLAYBACK,
        build: String = "",
    ) = gitHubIssueUrl("SN-4K7QX", description, build, category, ReportDevice.PHONE)

    @Test
    fun itOpensTheAppReportFormOnTheAppsRepository() {
        val url = phone("Froze")

        assertTrue(url.startsWith("https://github.com/kemuriXD/saikou-neo/issues/new?"), url)
        assertEquals("app-report.yml", query(url)["template"])
    }

    @Test
    fun itHoldsTheDescriptionCategoryDeviceAndCodeAndNothingElse() {
        val fields = query(phone("Froze after the opening"))

        assertEquals(setOf("template", "title", "what", "category", "device", "build", "code"), fields.keys)
        assertEquals("Playback: Froze after the opening", fields["title"])
        assertEquals("Froze after the opening", fields["what"])
        assertEquals("Playback", fields["category"])
        assertEquals("Phone", fields["device"])
        assertEquals("SN-4K7QX", fields["code"])
    }

    @Test
    fun aReportFromATvSaysTv() {
        val fields = query(gitHubIssueUrl("SN-4K7QX", "Froze", "TV: Living room", null, ReportDevice.TV))

        assertEquals("TV", fields["device"])
        assertEquals("", fields["category"])
        assertEquals("TV report: Froze", fields["title"])
    }

    @Test
    fun everyCategoryHasAName() {
        val names = ReportCategory.entries.map { query(phone("x", it))["category"] }

        assertEquals(listOf("Playback", "Matching", "Sync", "Source", "Display", "Other"), names)
    }

    @Test
    fun theTitleTakesTheFirstWordsOfTheFirstLine() {
        val title = query(phone("One two three four five six seven eight nine ten\nSecond line"))["title"]

        assertEquals("Playback: One two three four five six seven eight…", title)
    }

    @Test
    fun aLongWordStillGivesAShortTitle() {
        val title = query(phone("a".repeat(200)))["title"].orEmpty()

        assertTrue(title.length <= "Playback: ".length + 61, title)
        assertTrue(title.endsWith("…"), title)
    }

    @Test
    fun anEmptyDescriptionNamesTheCodeInTheTitle() {
        val fields = query(phone("  \n "))

        assertEquals("", fields["what"])
        assertEquals("Playback report SN-4K7QX", fields["title"])
        assertEquals("SN-4K7QX", fields["code"])
    }

    @Test
    fun itFillsInBuildAndDevice() {
        val fields = query(phone("Froze", build = "0.0.1-alpha, Nothing A001, Android 16 (36)"))

        assertEquals("0.0.1-alpha, Nothing A001, Android 16 (36)", fields["build"])
    }

    @Test
    fun buildAndDeviceComeFromTheVersionTheDeviceAndItsAndroid() {
        val device =
            mapOf(
                "version" to "0.0.1-alpha",
                "manufacturer" to "Nothing",
                "model" to "A001",
                "android" to "16 (36)",
                "network" to "wifi",
                "memory_total_mb" to "7403",
            )

        assertEquals("0.0.1-alpha, Nothing A001, Android 16 (36)", reportBuild(device))
        assertEquals("A001", reportBuild(mapOf("model" to "A001")))
    }

    @Test
    fun theBuildNamesTheChannelTheVersionLeavesOut() {
        val device = mapOf("version" to "0.1.0", "channel" to "alpha", "model" to "A001")

        assertEquals("0.1.0 alpha, A001", reportBuild(device))
        assertEquals("0.1.0 alpha", reportVersion(device))
        // Reports from older builds already have it in the version.
        assertEquals("0.0.1-alpha", reportVersion(mapOf("version" to "0.0.1-alpha", "channel" to "alpha")))
        assertEquals("alpha", reportVersion(mapOf("channel" to "alpha")))
    }

    @Test
    fun textIsEncodedSoItCantAddFields() {
        val description = "a&title=x b#c?d=é\n日本"

        val url = phone(description)

        assertEquals(description, query(url)["what"])
        assertTrue(url.none { it == ' ' || it == '#' || it == '\n' }, url)
        assertEquals("Playback: a&title=x b#c?d=é", query(url)["title"])
    }

    @Test
    fun aLongDescriptionIsCutSoTheLinkStaysShort() {
        val url = phone("日本".repeat(1_000))

        assertTrue(url.length <= MAX_ISSUE_URL, "${url.length}")
        assertTrue(query(url).getValue("what").startsWith("日本日本"))
        assertEquals("SN-4K7QX", query(url)["code"])
    }
}
