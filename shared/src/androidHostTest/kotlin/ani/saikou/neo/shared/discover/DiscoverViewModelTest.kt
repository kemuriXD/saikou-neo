package ani.saikou.neo.shared.discover

import ani.saikou.neo.shared.catalogue.AniZipClient
import ani.saikou.neo.shared.catalogue.AniZipEngine
import ani.saikou.neo.shared.catalogue.AnimeSeason
import ani.saikou.neo.shared.catalogue.ArtLibrary
import ani.saikou.neo.shared.catalogue.ArtSources
import ani.saikou.neo.shared.catalogue.FanartTvClient
import ani.saikou.neo.shared.catalogue.OfflineEngine
import ani.saikou.neo.shared.catalogue.RecordedEngine
import ani.saikou.neo.shared.catalogue.TmdbClient
import ani.saikou.neo.shared.catalogue.clientFor
import ani.saikou.neo.shared.home.RowState
import ani.saikou.neo.shared.search.SearchGenre
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.exception.ApolloNetworkException
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okio.Buffer
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverViewModelTest {
    private val main: TestDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun discoverViewModel(
        engine: HttpEngine = GenresEngine(),
        aniZip: HttpEngine = AniZipEngine("mappings"),
    ): DiscoverViewModel {
        val client = clientFor(engine, main)
        val sources =
            ArtSources(
                client,
                AniZipClient(aniZip, main),
                FanartTvClient(null, OfflineEngine, main),
                TmdbClient(null, OfflineEngine, main),
            )
        return DiscoverViewModel(client, ArtLibrary(sources, CoroutineScope(main)), AnimeSeason.FALL, 2026)
    }

    @Test
    fun restingOnAShowFindsItsArtAndKeepsTheRows() =
        runTest(main) {
            val aniZip = AniZipEngine("mappings")
            val viewModel = discoverViewModel(aniZip = aniZip)
            val card =
                viewModel.state
                    .first { it.rows[DiscoverRow.Genre(SearchGenre.ACTION)] is RowState.Loaded }
                    .rows
                    .let { (it.getValue(DiscoverRow.Genre(SearchGenre.ACTION)) as RowState.Loaded).items.first() }

            viewModel.rest(card)

            val state = viewModel.state.first { it.rested != null }
            assertEquals(card.id, state.rested?.card?.id)
            assertTrue(state.rows[DiscoverRow.Genre(SearchGenre.ACTION)] is RowState.Loaded)
        }

    private val rows =
        listOf(
            DiscoverRow.Season(AnimeSeason.FALL, 2026),
            DiscoverRow.Genre(SearchGenre.ACTION),
            DiscoverRow.Genre(SearchGenre.ROMANCE),
            DiscoverRow.Genre(SearchGenre.COMEDY),
            DiscoverRow.Genre(SearchGenre.FANTASY),
        )

    @Test
    fun startsWithThisSeasonThenAFewGenresLoading() {
        val viewModel = discoverViewModel()

        assertEquals(rows.associateWith { RowState.Loading }, viewModel.state.value.rows)
        assertEquals(
            rows,
            viewModel.state.value.rows.keys
                .toList(),
        )
    }

    @Test
    fun loadsEachRowFromAniList() =
        runTest(main) {
            val engine = GenresEngine()
            val viewModel = discoverViewModel(engine)

            val loaded = viewModel.settledRows()

            rows.forEach { assertTrue(assertIs<RowState.Loaded>(loaded[it]).items.isNotEmpty()) }
            val bodies = engine.asked.values
            assertTrue(bodies.any { "\"FALL\"" in it && "2026" in it })
            listOf("Action", "Romance", "Comedy", "Fantasy").forEach { genre ->
                assertTrue("\"sort\":[\"TRENDING_DESC\"]" in engine.asked.getValue(genre), genre)
            }
        }

    @Test
    fun genreRowsLeaveOutShowsAlreadyHigherUp() =
        runTest(main) {
            val engine =
                GenresEngine(
                    mapOf(
                        "season" to listOf(1, 2),
                        "Action" to listOf(1, 10, 11, 12),
                        "Romance" to listOf(10, 11, 20),
                        "Comedy" to listOf(20, 2, 10, 30),
                        "Fantasy" to listOf(11, 30, 40),
                    ),
                )
            val viewModel = discoverViewModel(engine)
            viewModel.settledRows()

            assertEquals(listOf(listOf(1, 2), listOf(10, 11, 12), listOf(20), listOf(30), listOf(40)), rows.map(viewModel::ids))
        }

    // The check from #731: with the same hits leading every genre, no two rows open with the same shows.
    @Test
    fun noTwoGenreRowsLeadWithTheSameShows() =
        runTest(main) {
            val hits = (100..149).toList()
            val viewModel = discoverViewModel(GenresEngine(rows.associate { it.key() to hits }))
            viewModel.settledRows()

            val shown = rows.flatMap(viewModel::ids)
            assertEquals(shown.distinct(), shown)
        }

    @Test
    fun aGenreRowHasAtMostTwentyShows() =
        runTest(main) {
            val viewModel = discoverViewModel(GenresEngine(mapOf("Action" to (1..50).toList())))
            viewModel.settledRows()

            assertEquals((1..20).toList(), viewModel.ids(rows[1]))
        }

    // So no card moves or goes once it's on screen, whichever row AniList answers first.
    @Test
    fun aRowWaitsForTheOnesAboveIt() =
        runTest(main) {
            val action = CompletableDeferred<Unit>()
            val engine = GenresEngine(mapOf("Action" to listOf(1, 2), "Romance" to listOf(2, 3)), holding = mapOf("Action" to action))
            val viewModel = discoverViewModel(engine)
            advanceUntilIdle()

            assertIs<RowState.Loaded>(viewModel.state.value.rows[rows[0]])
            rows.drop(1).forEach { assertEquals(RowState.Loading, viewModel.state.value.rows[it]) }

            action.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf(1, 2), viewModel.ids(rows[1]))
            assertEquals(listOf(3), viewModel.ids(rows[2]))
        }

    // Its shows may already be further down, where they stay.
    @Test
    fun aRowThatLoadsLateLeavesOutShowsOnScreen() =
        runTest(main) {
            val engine = GenresEngine(mapOf("Action" to listOf(1, 2), "Romance" to listOf(2, 3)), failing = mutableSetOf("Action"))
            val viewModel = discoverViewModel(engine)
            viewModel.settledRows()
            assertEquals(listOf(2, 3), viewModel.ids(rows[2]))

            engine.failing.clear()
            viewModel.retry()
            viewModel.settledRows()

            assertEquals(listOf(1), viewModel.ids(rows[1]))
            assertEquals(listOf(2, 3), viewModel.ids(rows[2]))
        }

    @Test
    fun aRowThatFailsLeavesTheOthers() =
        runTest(main) {
            val viewModel = discoverViewModel(GenresEngine(failing = mutableSetOf("season")))

            val loaded = viewModel.settledRows()

            assertEquals(RowState.Failed, loaded[rows.first()])
            rows.drop(1).forEach { assertIs<RowState.Loaded>(loaded[it]) }
            assertFalse(viewModel.state.value.offline)
        }

    @Test
    fun discoverIsOfflineWhenEveryRowFailsForTheNetwork() =
        runTest(main) {
            val viewModel = discoverViewModel(OfflineEngine)

            viewModel.settledRows()
            assertTrue(viewModel.state.value.offline)
        }

    @Test
    fun tryingAgainOnceOnlineLoadsTheRows() =
        runTest(main) {
            val engine = SwitchableEngine()
            val viewModel = discoverViewModel(engine)
            viewModel.settledRows()

            engine.online = true
            viewModel.retry()

            rows.forEach { assertEquals(RowState.Loading, viewModel.state.value.rows[it]) }
            val loaded = viewModel.settledRows()
            rows.forEach { assertIs<RowState.Loaded>(loaded[it]) }
            assertFalse(viewModel.state.value.offline)
        }

    @Test
    fun whileOfflineDiscoverTriesAgainEveryThirtySecondsOnlyWhileShown() =
        runTest(main) {
            val engine = SwitchableEngine()
            val viewModel = discoverViewModel(engine)
            viewModel.settledRows()

            advanceTimeBy(60_000)
            assertEquals(5, engine.requests)

            viewModel.watchOffline(true)
            advanceTimeBy(30_001)
            assertEquals(10, engine.requests)
            engine.online = true
            advanceTimeBy(30_000)

            viewModel.settledRows()
            assertFalse(viewModel.state.value.offline)
            viewModel.watchOffline(false)
        }
}

/** Waits until no row is loading. */
private suspend fun DiscoverViewModel.settledRows() = state.first { state -> RowState.Loading !in state.rows.values }.rows

/** Fails every request as if offline, until [online], then answers with the trending page. Counts the failed requests. */
private class SwitchableEngine : HttpEngine {
    private val recorded = RecordedEngine("browse-trending")
    var online = false
    var requests = 0

    override suspend fun execute(request: HttpRequest): HttpResponse {
        if (!online) {
            requests++
            throw ApolloNetworkException("Unable to resolve host")
        }
        return recorded.execute(request)
    }

    override fun close() {}
}

private fun DiscoverRow.key() = if (this is DiscoverRow.Genre) genre.aniListName else "season"

private fun DiscoverViewModel.ids(row: DiscoverRow) = assertIs<RowState.Loaded>(state.value.rows[row]).items.map { it.id }

/**
 * Answers each genre, or "season", with the shows [showing] lists for it, by default one of its own. A request in
 * [holding] waits for that first, and one in [failing] fails as if the connection dropped.
 */
private class GenresEngine(
    private val showing: Map<String, List<Int>> = emptyMap(),
    private val holding: Map<String, CompletableDeferred<Unit>> = emptyMap(),
    val failing: MutableSet<String> = mutableSetOf(),
) : HttpEngine {
    private val keys = listOf("Action", "Romance", "Comedy", "Fantasy", "season")

    /** The last request for each. */
    val asked = mutableMapOf<String, String>()

    override suspend fun execute(request: HttpRequest): HttpResponse {
        val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
        val key = keys.first { "\"genre\":\"$it\"" in body || (it == "season" && "\"season\":\"" in body) }
        asked[key] = body
        holding[key]?.await()
        if (key in failing) throw ApolloNetworkException("Unable to resolve host")
        val shows = showing[key] ?: listOf(1_000 + keys.indexOf(key))
        val media = shows.joinToString { """{"__typename":"Media","id":$it,"title":{"romaji":"Show $it"}}""" }
        val answer = """{"data":{"Page":{"pageInfo":{"hasNextPage":true},"media":[$media]}}}"""
        return HttpResponse.Builder(200).body(Buffer().writeUtf8(answer)).build()
    }

    override fun close() {}
}
