package ani.saikou.neo

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * The phone and TV UIs go in one APK, so a string name in both keeps only one module's text. Shared names are fine
 * only when the text is the same.
 */
class SharedStringNamesTest {
    private fun strings(module: String): Map<String, String> {
        val text = File("../$module/src/main/res/values/strings.xml").readText()
        return Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(text)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    @Test
    fun thePhoneAndTvShareNoStringNameWithDifferentText() {
        val phone = strings("ui-phone")
        val tv = strings("ui-tv")

        val clashes = phone.keys.filter { it in tv && phone[it] != tv[it] }.sorted()

        assertEquals(emptyList<String>(), clashes)
    }
}
