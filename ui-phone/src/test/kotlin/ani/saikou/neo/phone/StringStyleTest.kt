package ani.saikou.neo.phone

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** The app’s text follows one style, so the strings read the same on every screen. */
class StringStyleTest {
    private val files =
        File(
            "src",
        ).listFiles()
            .orEmpty()
            .map { File(it, "res/values") }
            .filter { it.isDirectory }
            .flatMap { it.listFiles().orEmpty().toList() }
            .filter { it.name.startsWith("strings") && it.extension == "xml" }

    private fun strings(): Map<String, String> =
        files
            .flatMap { file ->
                Regex("""<string\s+name="([^"]+)"[^>]*>([^<]*)</string>""")
                    .findAll(file.readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), ""))
                    .map { it.groupValues[1] to it.groupValues[2] }
                    .toList()
            }.toMap()

    @Test
    fun readsTheStringFiles() {
        assertEquals(true, strings().size > 100)
    }

    @Test
    fun noStringUsesAStraightApostrophe() {
        assertEquals(emptyList<String>(), straightApostrophes(strings()))
    }

    @Test
    fun theCheckFlagsAStraightApostropheEscapedOrNot() {
        val found = straightApostrophes(mapOf("a" to "Didn\\'t update", "b" to "Can't", "c" to "Couldn’t reach it"))
        assertEquals(listOf("a", "b"), found)
    }

    private fun straightApostrophes(strings: Map<String, String>) = strings.filterValues { it.contains('\'') }.keys.toList()
}
