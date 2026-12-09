package ani.saikou.neo.tv

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** The app’s text follows one style, so the strings read the same on every screen. */
class StringStyleTest {
    private val files = listOf("main", "alpha", "beta").map { File("src/$it/res/values/strings.xml") }.filter { it.exists() }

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

    @Test
    fun aSettingsHelpLineEndsWithoutAFullStop() {
        val ending =
            strings().filter { (name, text) ->
                name.startsWith("settings_") && name.endsWith("_help") && !name.endsWith("_panel_help") &&
                    text.trimEnd().endsWith(".")
            }
        assertEquals(emptyMap<String, String>(), ending)
    }

    @Test
    fun noSettingLabelUsesTitleCase() {
        val titled = strings().filter { (name, text) -> name.startsWith("settings_") && !name.endsWith("_help") && titleCase(text) }
        assertEquals(emptyMap<String, String>(), titled)
    }

    private fun straightApostrophes(strings: Map<String, String>) = strings.filterValues { it.contains('\'') }.keys.toList()

    // A short label whose later word starts with a capital, apart from product names.
    private fun titleCase(text: String): Boolean {
        val words = text.split(' ')
        return words.size in 2..4 &&
            words.drop(1).any { it !in names && it.length > 1 && it[0].isUpperCase() && it.drop(1).all(Char::isLowerCase) } &&
            text.none { it in ".?!:%" }
    }

    private val names = setOf("Discord", "Home", "Schedule", "Play", "Skip", "Settings")
}
