package ani.saikou.neo.shared.about

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.update.ReleaseChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A document About opens: the repo's own [files], which the app carries under legal/ (#724), shown in this order. The
 * order of the entries is the order About lists them in.
 */
public enum class LegalDocument(
    public val files: List<String>,
) {
    PRIVACY(listOf("PRIVACY.md")),
    DISCLAIMER(listOf("DISCLAIMER.md")),
    LICENCES(
        listOf(
            "THIRD_PARTY_NOTICES.md",
            "licenses/Apache-2.0.txt",
            "licenses/Apollo-Kotlin-MIT.txt",
            "licenses/uuid-MIT.txt",
            "licenses/fonts/AtkinsonHyperlegibleNext-OFL.txt",
            "licenses/fonts/BricolageGrotesque-OFL.txt",
            "licenses/fonts/SpaceGrotesk-OFL.txt",
        ),
    ),
    APP_LICENCE(listOf("LICENSE")),
    CREDITS(listOf("CREDITS.md")),
}

/** An open document: reading it, its text, or that it couldn't be read. */
public sealed interface DocumentPage {
    public data object Loading : DocumentPage

    public data class Shown(
        val blocks: List<TextBlock>,
    ) : DocumentPage

    public data object Failed : DocumentPage
}

/** Settings > About: the app's [version] and build [channel], null for a build that isn't released, and its documents. */
public data class AboutState(
    val version: String,
    val channel: ReleaseChannel?,
    val documents: List<LegalDocument> = LegalDocument.entries,
    val open: LegalDocument? = null,
    val page: DocumentPage? = null,
)

/**
 * Settings > About for a build of [version] from the [flavor] channel. Opening a document reads its files through
 * [read], given each one's path under legal/.
 */
public class AboutViewModel(
    version: String,
    flavor: String,
    private val read: suspend (path: String) -> String,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AboutState(version, ReleaseChannel.fromFlavor(flavor)))
    public val state: StateFlow<AboutState> = mutableState.asStateFlow()

    private var loading: Job? = null

    public fun open(document: LegalDocument) {
        loading?.cancel()
        mutableState.update { it.copy(open = document, page = DocumentPage.Loading) }
        loading =
            viewModelScope.launch {
                val page =
                    try {
                        DocumentPage.Shown(withContext(io) { blocksOf(document) })
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        DocumentPage.Failed
                    }
                mutableState.update { it.copy(page = page) }
            }
    }

    public fun close() {
        loading?.cancel()
        mutableState.update { it.copy(open = null, page = null) }
    }

    // The page is titled with the document's name, so its first file's title is left out. Each file after it starts
    // under its own name.
    private suspend fun blocksOf(document: LegalDocument) =
        document.files.flatMapIndexed { index, path ->
            val blocks = documentBlocks(read(path), markdown = path.endsWith(".md"))
            if (index == 0) {
                blocks.dropWhile { it is TextBlock.Heading && it.level == 1 }
            } else {
                listOf(TextBlock.Heading(path.substringAfterLast('/').substringBeforeLast('.'), 1)) + blocks
            }
        }
}
