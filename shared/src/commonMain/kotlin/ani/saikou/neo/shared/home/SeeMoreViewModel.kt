package ani.saikou.neo.shared.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.catalogue.AniListClient
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimePage
import ani.saikou.neo.shared.catalogue.AnimeSeason
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.ArtLibrary
import ani.saikou.neo.shared.catalogue.GenreFilter
import ani.saikou.neo.shared.catalogue.GenreOrder
import ani.saikou.neo.shared.catalogue.LoadProblem
import ani.saikou.neo.shared.catalogue.map
import ani.saikou.neo.shared.catalogue.problem
import ani.saikou.neo.shared.search.SearchGenre
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Whether more of the list can load. */
public enum class More {
    Loading,
    Ready,

    /** The last page couldn't load. Shows already loaded stay. */
    Failed,

    /** AniList has no more pages. */
    Done,
}

public data class SeeMoreState(
    val items: List<AnimeCard> = emptyList(),
    val more: More = More.Loading,
    /** The logo of the poster focus rests on, once found, for the screen to start loading. */
    val restingLogo: Logo.Image? = null,
    /** The show a list of recommendations is for, once its first page is in. */
    val show: AnimeTitle? = null,
    /** Why the last page couldn't load, while [more] is [More.Failed]. */
    val problem: LoadProblem? = null,
    /** Where to carry on with each show, by anime id, on a list of the shows being watched. */
    val progress: Map<Int, WatchProgress> = emptyMap(),
    /** What a genre is narrowed to. */
    val filter: GenreFilter = GenreFilter.NONE,
    /** True when AniList isn't answering and the last page is a saved or backup copy. */
    val saved: Boolean = false,
)

/** One page of a list, and the show it belongs to, if any. */
private class SeeMorePage(
    val page: AnimePage,
    val show: AnimeTitle? = null,
)

/** All of a list, a page at a time: one Home row, or a show's recommendations. */
public class SeeMoreViewModel private constructor(
    library: ArtLibrary,
    private val loadPage: suspend (page: Int, filter: GenreFilter) -> AniListResult<SeeMorePage>,
) : ViewModel() {
    /** All of one Home row. This season is [season] of [year]. */
    public constructor(
        client: AniListClient,
        library: ArtLibrary,
        row: HomeRow,
        season: AnimeSeason,
        year: Int,
    ) : this(library, { page, _ -> client.row(row, season, year, page).map { SeeMorePage(it) } })

    public companion object {
        /** Every anime AniList's users recommend for [animeId], best rated first. */
        public fun recommendations(
            client: AniListClient,
            library: ArtLibrary,
            animeId: Int,
        ): SeeMoreViewModel =
            SeeMoreViewModel(library, { page, _ -> client.recommendations(animeId, page).map { SeeMorePage(it.page, it.show) } })

        /** The anime of one genre in [order], which can be narrowed with [filter]. */
        public fun genre(
            client: AniListClient,
            library: ArtLibrary,
            genre: SearchGenre,
            order: GenreOrder = GenreOrder.POPULAR,
        ): SeeMoreViewModel =
            SeeMoreViewModel(library, { page, filter ->
                client.genre(genre.aniListName, page, order = order, filter = filter).map { SeeMorePage(it) }
            })
    }

    private val mutableState = MutableStateFlow(SeeMoreState())
    public val state: StateFlow<SeeMoreState> = mutableState.asStateFlow()
    private var loadedPages = 0
    private var loading: Job? = null
    private val resting = Resting(viewModelScope, library) { logo -> mutableState.update { it.copy(restingLogo = logo) } }

    init {
        load()
    }

    /** Loads the next page, unless one is on its way, the last one failed or there are none left. */
    public fun loadMore() {
        if (state.value.more == More.Ready) load()
    }

    /** Narrows a genre to [filter] and loads it again from the start. */
    public fun filter(filter: GenreFilter) {
        if (filter == state.value.filter) return
        loading?.cancel()
        loadedPages = 0
        // Shows that ignore the new filter would be wrong, so they go while the filtered ones load.
        mutableState.update { SeeMoreState(filter = filter, saved = it.saved) }
        load()
    }

    /** Call with the poster focus moves to. Resting on one finds its art. */
    public fun rest(card: AnimeCard?) {
        resting.on(card)
    }

    /** Loads the page that failed again. */
    public fun retry() {
        if (state.value.more == More.Failed) load()
    }

    private fun load() {
        mutableState.update { it.copy(more = More.Loading, problem = null) }
        loading =
            viewModelScope.launch {
                val loaded =
                    when (val result = loadPage(loadedPages + 1, state.value.filter)) {
                        is AniListResult.Success -> {
                            mutableState.update { it.copy(saved = result.saved) }
                            result.value
                        }

                        is AniListResult.Failure -> {
                            mutableState.update { it.copy(more = More.Failed, problem = result.error.problem) }
                            return@launch
                        }
                    }
                loadedPages++
                val page = loaded.page
                val show = loaded.show
                mutableState.update { state ->
                    // AniList's order moves between requests, so a page can repeat a show an earlier one had.
                    val shown = state.items.mapTo(HashSet()) { it.id }
                    state.copy(
                        items = state.items + page.items.filter { it.id !in shown },
                        more = if (page.hasNextPage) More.Ready else More.Done,
                        show = state.show ?: show,
                    )
                }
            }
    }
}
