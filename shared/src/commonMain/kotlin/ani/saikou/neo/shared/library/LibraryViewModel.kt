package ani.saikou.neo.shared.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.account.ListChange
import ani.saikou.neo.shared.account.SignedInAccount
import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.catalogue.LoadProblem
import ani.saikou.neo.shared.catalogue.problem
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock

/** What Library shows besides the picked list, filter and sort. */
public sealed interface LibraryContent {
    /** Reading the lists from AniList. */
    public data object Loading : LibraryContent

    /** No AniList account, or a token that ran out or that AniList refused. */
    public data object SignedOut : LibraryContent

    /** AniList couldn't be read. There's no saved copy of the lists (ADR 0086). */
    public data class Failed(
        val problem: LoadProblem,
    ) : LibraryContent

    /** The lists as AniList sent them. An empty [shows] is an empty list or a filter that leaves nothing. */
    public data class Ready(
        val profile: LibraryProfile,
        val counts: Map<LibraryList, Int>,
        /** The picked list's shows, filtered and sorted. */
        val shows: List<LibraryShow>,
        /** When AniList sent the lists, in seconds since 1970. */
        val syncedAt: Long,
    ) : LibraryContent
}

public data class LibraryState(
    val choice: LibraryChoice = LibraryChoice(),
    val content: LibraryContent = LibraryContent.Loading,
)

/**
 * The signed-in user's AniList lists and profile, for Library. The list, filter and sort picked are kept in [choices].
 * Each change this TV makes to the list ([changes]) reads it again, keeping the lists on screen until the new ones come.
 */
public class LibraryViewModel(
    private val account: suspend () -> SignedInAccount?,
    private val client: LibraryClient,
    private val choices: LibraryChoices,
    changes: Flow<ListChange> = emptyFlow(),
    /** The time now, in seconds since 1970. */
    private val now: () -> Long = { Clock.System.now().epochSeconds },
) : ViewModel() {
    private val mutableState = MutableStateFlow(LibraryState())
    public val state: StateFlow<LibraryState> = mutableState.asStateFlow()
    private var library: Library? = null
    private var syncedAt: Long = 0
    private var loading: Job? = null

    init {
        viewModelScope.launch {
            choices.libraryChoice()?.let { saved -> mutableState.update { it.copy(choice = saved) } }
            load()
            changes.collect { load() }
        }
    }

    /** Shows [list], keeping the filter and sort. */
    public fun pick(list: LibraryList) {
        choose { it.copy(list = list) }
    }

    public fun filter(filter: LibraryFilter) {
        choose { it.copy(filter = filter) }
    }

    public fun sort(sort: LibrarySort) {
        choose { it.copy(sort = sort) }
    }

    /** Reads the lists again after they failed. */
    public fun retry() {
        if (state.value.content is LibraryContent.Failed) {
            mutableState.update { it.copy(content = LibraryContent.Loading) }
            load()
        }
    }

    private fun choose(change: (LibraryChoice) -> LibraryChoice) {
        mutableState.update { it.copy(choice = change(it.choice)) }
        show()
        val choice = state.value.choice
        viewModelScope.launch { choices.saveLibraryChoice(choice) }
    }

    private fun load() {
        loading?.cancel()
        loading =
            viewModelScope.launch {
                val signedIn = account()?.takeIf { it.token.expiresAtEpochSeconds > now() }
                if (signedIn == null) {
                    signedOut()
                    return@launch
                }
                when (val read = client.library(signedIn.token, signedIn.profile.id)) {
                    is AniListResult.Success -> {
                        library = read.value
                        syncedAt = now()
                        show()
                    }

                    is AniListResult.Failure -> {
                        if (read.error == AniListError.SignedOut) {
                            signedOut()
                        } else if (library == null) {
                            // Lists already shown stay when reading them again fails.
                            mutableState.update { it.copy(content = LibraryContent.Failed(read.error.problem)) }
                        }
                    }
                }
            }
    }

    private fun signedOut() {
        library = null
        mutableState.update { it.copy(content = LibraryContent.SignedOut) }
    }

    private fun show() {
        val library = library ?: return
        mutableState.update {
            it.copy(content = LibraryContent.Ready(library.profile, library.counts, library.shown(it.choice), syncedAt))
        }
    }
}
