package ani.saikou.neo.shared.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.neo.shared.catalogue.AniListClient
import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeSeason
import ani.saikou.neo.shared.catalogue.ArtLibrary
import ani.saikou.neo.shared.catalogue.GenreOrder
import ani.saikou.neo.shared.catalogue.map
import ani.saikou.neo.shared.home.RETRY_EVERY
import ani.saikou.neo.shared.home.RestedShow
import ani.saikou.neo.shared.home.Resting
import ani.saikou.neo.shared.home.RowState
import ani.saikou.neo.shared.search.SearchGenre
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// The genres Discover has a row for, after this season.
private val genres = listOf(SearchGenre.ACTION, SearchGenre.ROMANCE, SearchGenre.COMEDY, SearchGenre.FANTASY)

// Trending genres share many shows, so each row asks for more than it shows, to fill up from after those are left out.
private const val GENRE_FETCH = 50
private const val ROW_SHOWS = 20

/** One theme on Discover. */
public sealed interface DiscoverRow {
    /** What's airing in [season] of [year], most popular first. */
    public data class Season(
        val season: AnimeSeason,
        val year: Int,
    ) : DiscoverRow

    /** What's trending in [genre], less the shows in other rows. */
    public data class Genre(
        val genre: SearchGenre,
    ) : DiscoverRow
}

public data class DiscoverState(
    /** Every row, in order. */
    val rows: Map<DiscoverRow, RowState>,
    /** True when every row failed because AniList couldn't be reached. */
    val offline: Boolean = false,
    /** The show focus rests on. */
    val rested: RestedShow? = null,
)

/**
 * Loads Discover's rows from AniList: [season] of [year], then a few genres. No show is in two rows: each leaves out the
 * ones already shown, so a row waits for those above it, and cards on screen stay where they are. As on Home, a row that
 * fails is left out, and when they all fail for the network Discover is offline and tries again every 30 seconds while
 * that's on screen. The show focus rests on gets its art from [library].
 */
public class DiscoverViewModel(
    private val client: AniListClient,
    library: ArtLibrary,
    season: AnimeSeason,
    year: Int,
) : ViewModel() {
    private val rows = listOf(DiscoverRow.Season(season, year)) + genres.map { DiscoverRow.Genre(it) }
    private val mutableState = MutableStateFlow(DiscoverState(rows.associateWith { RowState.Loading }))
    public val state: StateFlow<DiscoverState> = mutableState.asStateFlow()

    // Rows AniList has answered, or not, that wait for one above them.
    private val answers = mutableMapOf<DiscoverRow, AniListResult<List<AnimeCard>>>()
    private var offlineInView = false
    private var retrying: Job? = null

    private val resting = Resting(viewModelScope, library) { rested -> mutableState.update { it.copy(rested = rested) } }

    init {
        rows.forEach(::load)
    }

    /** Loads the rows that failed again, in their places. Discover stays offline until one loads. */
    public fun retry() {
        val failed = rows.filter { state.value.rows[it] == RowState.Failed }
        if (failed.isEmpty()) return
        mutableState.update { state -> state.copy(rows = state.rows + failed.associateWith { RowState.Loading }) }
        failed.forEach(::load)
    }

    /** Focus is on [card], or off the shows. */
    public fun rest(card: AnimeCard?) {
        resting.on(card)
    }

    /** Call with true while the offline screen is shown, and false once it isn't, so Discover only tries again while seen. */
    public fun watchOffline(inView: Boolean) {
        offlineInView = inView
        retryLater()
    }

    private fun load(row: DiscoverRow) {
        viewModelScope.launch {
            val result =
                when (row) {
                    is DiscoverRow.Season -> client.season(row.season, row.year)
                    is DiscoverRow.Genre -> client.genre(row.genre.aniListName, perPage = GENRE_FETCH, order = GenreOrder.TRENDING)
                }
            answers[row] = result.map { it.items }
            showAnswered()
            retryLater()
        }
    }

    /** Shows the rows that have an answer, from the top down to the first one still on its way. */
    private fun showAnswered() {
        for (row in rows) {
            if (state.value.rows[row] != RowState.Loading) continue
            val answer = answers.remove(row) ?: return
            mutableState.update { it.with(row, answer) }
        }
    }

    private fun DiscoverState.with(
        row: DiscoverRow,
        answer: AniListResult<List<AnimeCard>>,
    ): DiscoverState {
        if (answer is AniListResult.Success) {
            val shown = rows.values.filterIsInstance<RowState.Loaded>().flatMapTo(HashSet()) { it.items.map(AnimeCard::id) }
            val items = answer.value.filter { it.id !in shown }.take(ROW_SHOWS)
            return copy(rows = rows + (row to RowState.Loaded(items)), offline = false)
        }
        val next = rows + (row to RowState.Failed)
        val network = (answer as AniListResult.Failure).error is AniListError.Network
        return copy(rows = next, offline = offline || (network && next.values.all { it == RowState.Failed }))
    }

    /** Starts the 30 second timer over, if Discover is offline and that's on screen. */
    private fun retryLater() {
        retrying?.cancel()
        if (!offlineInView || !state.value.offline) return
        retrying =
            viewModelScope.launch {
                delay(RETRY_EVERY)
                retry()
            }
    }
}
