package ani.saikou.neo

import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Files that hold a sign-in stay on the device: no backup and no device transfer takes them. */
class BackupRulesTest {
    private val signIns = listOf("anilist_account.xml", "myanimelist_account.xml", "myanimelist_sign_in.xml", "discord_phone.xml")

    private fun excluded(section: Element): Set<String> {
        val rules = section.getElementsByTagName("exclude")
        return (0 until rules.length)
            .map { rules.item(it) as Element }
            .filter { it.getAttribute("domain") == "sharedpref" }
            .map { it.getAttribute("path") }
            .toSet()
    }

    private fun read(path: String): Element =
        DocumentBuilderFactory
            .newInstance()
            .newDocumentBuilder()
            .parse(File(path))
            .documentElement

    @Test
    fun androidElevenAndOlderBackUpNoSignIn() {
        val kept = excluded(read("src/main/res/xml/backup_rules.xml"))

        signIns.forEach { assertTrue("$it is backed up", it in kept) }
    }

    @Test
    fun androidTwelveAndNewerBackUpOrTransferNoSignIn() {
        val rules = read("src/main/res/xml/data_extraction_rules.xml")

        listOf("cloud-backup", "device-transfer").forEach { name ->
            val kept = excluded(rules.getElementsByTagName(name).item(0) as Element)
            signIns.forEach { assertTrue("$it is in $name", it in kept) }
        }
    }
}
