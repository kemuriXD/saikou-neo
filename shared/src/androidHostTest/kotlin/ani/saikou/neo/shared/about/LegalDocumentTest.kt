package ani.saikou.neo.shared.about

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The documents About lists are the repo's own files, which the app carries under legal/. */
class LegalDocumentTest {
    // Host tests run in the module's folder.
    private val repo = File("..")

    @Test
    fun everyDocumentAboutListsIsInTheRepoAndNotEmpty() {
        LegalDocument.entries.flatMap { it.files }.forEach { path ->
            val file = File(repo, path)
            assertTrue(file.isFile, "$path is missing")
            assertTrue(file.readText().isNotBlank(), "$path is empty")
        }
    }

    @Test
    fun everyLicenceInTheRepoIsInOpenSourceLicences() {
        val licences =
            File(repo, "licenses")
                .walk()
                .filter { it.isFile }
                .map { it.relativeTo(repo).invariantSeparatorsPath }
                .toSet()

        assertEquals(
            licences,
            LegalDocument.LICENCES.files
                .filter { it.startsWith("licenses/") }
                .toSet(),
        )
    }
}
