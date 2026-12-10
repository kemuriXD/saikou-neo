package ani.saikou.neo.shared.about

import ani.saikou.neo.shared.update.ReleaseChannel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.io.IOException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class AboutViewModelTest {
    private val main = UnconfinedTestDispatcher()

    init {
        Dispatchers.setMain(main)
    }

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private val files = mutableMapOf<String, String>()
    private val asked = mutableListOf<String>()

    private fun model(
        version: String = "0.9.1",
        flavor: String = "beta",
        read: suspend (String) -> String = { path ->
            asked += path
            files[path] ?: throw IOException("No $path")
        },
    ) = AboutViewModel(version, flavor, read, main)

    @Test
    fun itShowsTheVersionAndTheBuildChannel() {
        val state = model(version = "0.9.1", flavor = "alpha").state.value

        assertEquals("0.9.1", state.version)
        assertEquals(ReleaseChannel.ALPHA, state.channel)
    }

    @Test
    fun aBuildThatIsNotReleasedHasNoChannel() {
        assertNull(model(flavor = "unknown").state.value.channel)
    }

    @Test
    fun itListsThePrivacyPolicyFirstThenTheOtherDocuments() {
        assertEquals(
            listOf(
                LegalDocument.PRIVACY,
                LegalDocument.DISCLAIMER,
                LegalDocument.LICENCES,
                LegalDocument.APP_LICENCE,
                LegalDocument.CREDITS,
            ),
            model().state.value.documents,
        )
    }

    @Test
    fun openingADocumentShowsItsText() {
        files["PRIVACY.md"] = "# Privacy policy\n\nWe keep nothing.\n"
        val model = model()

        model.open(LegalDocument.PRIVACY)

        val state = model.state.value
        assertEquals(LegalDocument.PRIVACY, state.open)
        assertEquals(DocumentPage.Shown(listOf(TextBlock.Paragraph("We keep nothing."))), state.page)
    }

    @Test
    fun aDocumentOfSeveralFilesReadsThemInOrderUnderTheirNames() {
        LegalDocument.LICENCES.files.forEach { files[it] = "Text of $it" }
        files["THIRD_PARTY_NOTICES.md"] = "# Third-party notices\n\nEverything here keeps its licence."
        val model = model()

        model.open(LegalDocument.LICENCES)

        assertEquals(LegalDocument.LICENCES.files, asked)
        val blocks = (model.state.value.page as DocumentPage.Shown).blocks
        assertEquals(TextBlock.Paragraph("Everything here keeps its licence."), blocks[0])
        assertEquals(TextBlock.Heading("Apache-2.0", 1), blocks[1])
        assertEquals(TextBlock.Paragraph("Text of licenses/Apache-2.0.txt"), blocks[2])
    }

    @Test
    fun aDocumentLoadsBeforeItShows() {
        val text = CompletableDeferred<String>()
        val model = model(read = { text.await() })

        model.open(LegalDocument.DISCLAIMER)
        assertEquals(DocumentPage.Loading, model.state.value.page)

        text.complete("Use it at your own risk.")
        assertEquals(DocumentPage.Shown(listOf(TextBlock.Paragraph("Use it at your own risk."))), model.state.value.page)
    }

    @Test
    fun aDocumentThatCannotBeReadSaysSo() {
        val model = model()

        model.open(LegalDocument.CREDITS)

        assertEquals(DocumentPage.Failed, model.state.value.page)
    }

    @Test
    fun closingADocumentGoesBackToTheList() {
        files["CREDITS.md"] = "Thanks."
        val model = model()
        model.open(LegalDocument.CREDITS)

        model.close()

        assertNull(model.state.value.open)
        assertNull(model.state.value.page)
    }

    @Test
    fun aDocumentStillLoadingWhenClosedDoesNotComeBack() {
        val text = CompletableDeferred<String>()
        val model = model(read = { text.await() })
        model.open(LegalDocument.DISCLAIMER)

        model.close()
        text.complete("Late.")

        assertNull(model.state.value.page)
    }
}
