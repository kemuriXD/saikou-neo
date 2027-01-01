package ani.saikou.neo.shared.search

import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.KitsuClient
import ani.saikou.neo.shared.catalogue.LoadProblem
import ani.saikou.neo.shared.catalogue.OfflineEngine
import ani.saikou.neo.shared.catalogue.QueryEngine
import ani.saikou.neo.shared.catalogue.RecordedEngine
import ani.saikou.neo.shared.catalogue.SearchFilter
import ani.saikou.neo.shared.catalogue.ShowArt
import ani.saikou.neo.shared.catalogue.SilentEngine
import ani.saikou.neo.shared.catalogue.SiteEngine
import ani.saikou.neo.shared.catalogue.art
import ani.saikou.neo.shared.catalogue.clientFor
import ani.saikou.neo.shared.home.Logo
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import okio.Buffer
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTest {
    private val main: TestDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    private fun search(
        engine: HttpEngine = RecordedEngine("search"),
        kitsu: String = "none",
        recent: RecentSearches = FakeRecentSearches(),
        art: suspend (AnimeCard) -> ShowArt? = { null },
    ) = SearchViewModel(clientFor(engine, main), KitsuClient(SiteEngine("kitsu") { kitsu }, main), recent, art)

    // AniList finds nothing for the text, then has the card for the id Kitsu suggests.
    private fun typoEngine() = QueryEngine("search-none", mapOf("\"operationName\":\"AnimeCard\"" to "search"))

    private fun SearchViewModel.typeEach(text: String) = text.forEach { type(it) }

    @Test
    fun nothingIsSearchedBeforeYouType() =
        runTest(main) {
            val engine = RecordedEngine("search")
            val viewModel = search(engine)
            advanceUntilIdle()

            assertEquals(SearchState(), viewModel.state.value)
            assertTrue(engine.requestBodies.isEmpty())
        }

    @Test
    fun typingSearchesOnceYouPause() =
        runTest(main) {
            val engine = RecordedEngine("search")
            val viewModel = search(engine)

            viewModel.typeEach("fri")
            advanceTimeBy(100)
            viewModel.type('e')
            advanceUntilIdle()

            assertTrue("\"search\":\"frie\"" in engine.requestBodies.single())
            val found = assertIs<SearchResults.Found>(viewModel.state.value.results)
            assertEquals("frie", found.query)
            assertEquals(154587, found.items.first().id)
        }

    @Test
    fun resultsStayWhileTheNextSearchLoads() =
        runTest(main) {
            val viewModel = search()
            viewModel.typeEach("fri")
            advanceUntilIdle()

            viewModel.type('e')

            assertEquals("frie", viewModel.state.value.query)
            assertEquals("fri", assertIs<SearchResults.Found>(viewModel.state.value.results).query)
        }

    @Test
    fun noMatchesFindsNothing() =
        runTest(main) {
            val viewModel = search(RecordedEngine("search-none"))

            viewModel.typeEach("sakamota dyas")
            advanceUntilIdle()

            val found = assertIs<SearchResults.Found>(viewModel.state.value.results)
            assertEquals("sakamota dyas", found.query)
            assertTrue(found.items.isEmpty())
        }

    // What an earlier query found says nothing about the one typed now.
    @Test
    fun findingNothingReplacesWhatWasFoundBefore() =
        runTest(main) {
            val viewModel = search(QueryEngine("search", mapOf("\"search\":\"frieren x\"" to "search-none")))
            viewModel.typeEach("frieren")
            advanceUntilIdle()

            viewModel.typeEach(" x")
            advanceUntilIdle()

            val found = assertIs<SearchResults.Found>(viewModel.state.value.results)
            assertEquals("frieren x", found.query)
            assertTrue(found.items.isEmpty())
        }

    // Typed slowly, each prefix is searched. A short one finds something; the misspelt title finds nothing.
    @Test
    fun aMisspeltTitleTypedKeyByKeyGetsTheSuggestion() =
        runTest(main) {
            val engine =
                QueryEngine(
                    "search-none",
                    mapOf("\"search\":\"fr\"" to "search", "\"operationName\":\"AnimeCard\"" to "search"),
                )
            val viewModel = search(engine, kitsu = "sakamota-dyas")

            "frieran".forEach {
                viewModel.type(it)
                advanceUntilIdle()
            }

            val found = assertIs<SearchResults.Found>(viewModel.state.value.results)
            assertEquals("frieran", viewModel.state.value.query)
            assertEquals("frieran", found.query)
            assertTrue(found.items.isEmpty())
            assertEquals(154587, found.suggestion?.id)
        }

    // Finding nothing isn't worth keeping on screen under a query it wasn't for.
    @Test
    fun afterFindingNothingTheNextSearchLoads() =
        runTest(main) {
            val viewModel = search(RecordedEngine("search-none"))
            viewModel.typeEach("friera")
            advanceUntilIdle()

            viewModel.type('n')

            assertEquals(SearchResults.Loading, viewModel.state.value.results)
        }

    @Test
    fun anOlderSearchAnsweringLateDoesNotWin() =
        runTest(main) {
            val engine = LateEngine(late = "\"search\":\"fri\"")
            val viewModel = search(engine)
            viewModel.typeEach("fri")
            advanceTimeBy(400)
            assertEquals(1, engine.asked)

            viewModel.type('e')
            advanceUntilIdle()

            assertEquals(2, engine.asked)
            val found = assertIs<SearchResults.Found>(viewModel.state.value.results)
            assertEquals("frie", found.query)
            assertEquals(154587, found.items.first().id)
        }

    @Test
    fun findingNothingAgainSaysWhatWasSearched() =
        runTest(main) {
            val viewModel = search(RecordedEngine("search-none"))
            viewModel.typeEach("sakamota")
            advanceUntilIdle()

            viewModel.typeEach(" dyas")
            advanceUntilIdle()

            assertEquals("sakamota dyas", assertIs<SearchResults.Found>(viewModel.state.value.results).query)
        }

    @Test
    fun findingNothingSuggestsTheShowKitsuThinksYouMeant() =
        runTest(main) {
            val engine = typoEngine()
            val viewModel = search(engine, kitsu = "sakamota-dyas")

            viewModel.typeEach("sakamota dyas")
            advanceUntilIdle()

            val found = assertIs<SearchResults.Found>(viewModel.state.value.results)
            assertTrue(found.items.isEmpty())
            assertEquals(154587, found.suggestion?.id)
            assertTrue("\"id\":177709" in engine.requestBodies.last())
        }

    @Test
    fun withNothingFromKitsuThereIsNoSuggestion() =
        runTest(main) {
            val viewModel = search(typoEngine(), kitsu = "none")

            viewModel.typeEach("zzzzqqq")
            advanceUntilIdle()

            assertEquals(null, assertIs<SearchResults.Found>(viewModel.state.value.results).suggestion)
        }

    @Test
    fun deleteRemovesTheLastLetterAndClearEmptiesTheQuery() =
        runTest(main) {
            val engine = RecordedEngine("search")
            val viewModel = search(engine)
            viewModel.typeEach("fri")
            viewModel.delete()
            assertEquals("fr", viewModel.state.value.query)

            viewModel.clear()
            advanceUntilIdle()

            assertEquals(SearchState(), viewModel.state.value)
            assertTrue(engine.requestBodies.isEmpty())
        }

    @Test
    fun spacesAloneSearchNothing() =
        runTest(main) {
            val engine = RecordedEngine("search")
            val viewModel = search(engine)

            viewModel.type(' ')
            advanceUntilIdle()

            assertEquals(SearchState(), viewModel.state.value)
            assertTrue(engine.requestBodies.isEmpty())
        }

    @Test
    fun resultsAreForTheQueryWithoutSpacesAtItsEnds() =
        runTest(main) {
            val viewModel = search()

            viewModel.typeEach("frieren ")
            advanceUntilIdle()

            assertEquals("frieren", assertIs<SearchResults.Found>(viewModel.state.value.results).query)
        }

    @Test
    fun allIsChosenToBeginWithAndNarrowsNothing() =
        runTest(main) {
            val engine = RecordedEngine("search")
            val viewModel = search(engine)

            viewModel.typeEach("frieren")
            advanceUntilIdle()

            assertEquals(SearchFilter.ALL, viewModel.state.value.filter)
            assertFalse("\"formatIn\":" in engine.requestBodies.single())
            assertFalse("\"status\":" in engine.requestBodies.single())
        }

    @Test
    fun choosingAFilterSearchesAgainWithItAndKeepsTheQuery() =
        runTest(main) {
            val engine = QueryEngine("search", mapOf("\"formatIn\":[\"MOVIE\"]" to "search-country"))
            val viewModel = search(engine)
            viewModel.typeEach("frieren")
            advanceUntilIdle()

            viewModel.filter(SearchFilter.MOVIES)
            advanceUntilIdle()

            assertTrue("\"search\":\"frieren\"" in engine.requestBodies.last())
            assertEquals("frieren", viewModel.state.value.query)
            assertEquals(SearchFilter.MOVIES, viewModel.state.value.filter)
            assertEquals(99935, assertIs<SearchResults.Found>(viewModel.state.value.results).items.single().id)
        }

    @Test
    fun eachFilterAsksAniListForItsShows() =
        runTest(main) {
            val engine = RecordedEngine("search")
            val viewModel = search(engine)
            viewModel.typeEach("frieren")
            advanceUntilIdle()

            viewModel.filter(SearchFilter.TV)
            advanceUntilIdle()
            assertTrue("\"formatIn\":[\"TV\",\"TV_SHORT\"]" in engine.requestBodies.last())

            viewModel.filter(SearchFilter.AIRING)
            advanceUntilIdle()
            assertTrue("\"status\":\"RELEASING\"" in engine.requestBodies.last())
            assertFalse("\"formatIn\":" in engine.requestBodies.last())
        }

    // Results that ignore the filter would be wrong, so they go while the filtered ones load.
    @Test
    fun aNewFilterLoadsInPlaceOfTheOldResults() =
        runTest(main) {
            val viewModel = search(QueryEngine("search", mapOf("\"formatIn\":[\"MOVIE\"]" to "search-none")))
            viewModel.typeEach("frieren")
            advanceUntilIdle()

            viewModel.filter(SearchFilter.MOVIES)
            assertEquals(SearchResults.Loading, viewModel.state.value.results)
            advanceUntilIdle()

            assertTrue(assertIs<SearchResults.Found>(viewModel.state.value.results).items.isEmpty())
        }

    // The query was spelled right; the filter left nothing. A suggestion would be for a show the filter leaves out.
    @Test
    fun aFilterThatFindsNothingSuggestsNothing() =
        runTest(main) {
            val engine = typoEngine()
            val viewModel = search(engine, kitsu = "sakamota-dyas")
            viewModel.filter(SearchFilter.AIRING)

            viewModel.typeEach("sakamoto days")
            advanceUntilIdle()

            assertEquals(null, assertIs<SearchResults.Found>(viewModel.state.value.results).suggestion)
            assertFalse(engine.requestBodies.any { "\"operationName\":\"AnimeCard\"" in it })
        }

    @Test
    fun aFilterChosenBeforeTypingWaitsForTheQuery() =
        runTest(main) {
            val engine = RecordedEngine("search")
            val viewModel = search(engine)

            viewModel.filter(SearchFilter.TV)
            advanceUntilIdle()
            assertTrue(engine.requestBodies.isEmpty())

            viewModel.typeEach("fri")
            advanceUntilIdle()
            assertTrue("\"formatIn\":[\"TV\",\"TV_SHORT\"]" in engine.requestBodies.single())
        }

    @Test
    fun choosingTheSameFilterAgainSearchesNothing() =
        runTest(main) {
            val engine = RecordedEngine("search")
            val viewModel = search(engine)
            viewModel.typeEach("fri")
            advanceUntilIdle()

            viewModel.filter(SearchFilter.ALL)
            advanceUntilIdle()

            assertEquals(1, engine.requestBodies.size)
        }

    @Test
    fun aFailedSearchCanBeTriedAgain() =
        runTest(main) {
            val viewModel = search(OfflineEngine)
            viewModel.typeEach("fri")
            advanceUntilIdle()
            assertIs<SearchResults.Failed>(viewModel.state.value.results)

            viewModel.retry()

            assertEquals(SearchResults.Loading, viewModel.state.value.results)
        }

    @Test
    fun noNetworkSaysSo() =
        runTest(main) {
            val viewModel = search(OfflineEngine)

            viewModel.typeEach("fri")
            advanceUntilIdle()

            assertEquals(SearchResults.Failed(LoadProblem.NO_NETWORK), viewModel.state.value.results)
        }

    @Test
    fun beingRateLimitedSaysSo() =
        runTest(main) {
            val viewModel = search(RecordedEngine("rate-limited", status = 429))

            viewModel.typeEach("fri")
            advanceUntilIdle()

            assertEquals(SearchResults.Failed(LoadProblem.RATE_LIMITED), viewModel.state.value.results)
        }

    @Test
    fun recentSearchesShowWhenSearchOpens() =
        runTest(main) {
            val viewModel = search(recent = FakeRecentSearches("frieren", "one piece"))
            advanceUntilIdle()

            assertEquals(listOf("frieren", "one piece"), viewModel.state.value.recent)
        }

    @Test
    fun openingAResultSavesItsSearchFirst() =
        runTest(main) {
            val recent = FakeRecentSearches("one piece")
            val viewModel = search(recent = recent)
            viewModel.typeEach("frieren ")
            advanceUntilIdle()

            viewModel.openedResult()
            advanceUntilIdle()

            assertEquals(listOf("frieren", "one piece"), recent.saved.value)
            assertEquals(listOf("frieren", "one piece"), viewModel.state.value.recent)
        }

    // Only a search that found something was worth running, so nothing else is saved.
    @Test
    fun openingBeforeResultsSavesNothing() =
        runTest(main) {
            val recent = FakeRecentSearches()
            val viewModel = search(engine = SilentEngine, recent = recent)
            viewModel.typeEach("fri")
            advanceTimeBy(1000)

            viewModel.openedResult()
            runCurrent()

            assertTrue(recent.saved.value.isEmpty())
        }

    @Test
    fun choosingARecentSearchFillsItInAndSearchesAtOnce() =
        runTest(main) {
            val engine = RecordedEngine("search")
            val viewModel = search(engine)
            viewModel.typeEach("x")

            viewModel.searchAgain("frie")
            assertEquals("frie", viewModel.state.value.query)
            runCurrent()

            assertTrue("\"search\":\"frie\"" in engine.requestBodies.single())
            advanceUntilIdle()
            assertEquals("frie", assertIs<SearchResults.Found>(viewModel.state.value.results).query)
        }

    @Test
    fun beforeYouTypeThereIsWhatsPopularAndAPictureForEachGenre() =
        runTest(main) {
            val engine = RecordedEngine("search-start")
            val viewModel = search(engine)

            viewModel.showStart()
            viewModel.showStart()
            advanceUntilIdle()
            viewModel.showStart()
            advanceUntilIdle()

            val state = viewModel.state.value
            assertEquals(listOf(154587), state.popular.map { it.id })
            // The second genre's most popular show is the first's too, so it takes the next one with a picture.
            assertEquals("https://example.com/1.jpg", state.genreArt[SearchGenre.ACTION])
            assertEquals("https://example.com/3.jpg", state.genreArt[SearchGenre.COMEDY])
            assertEquals(null, state.genreArt[SearchGenre.MUSIC])
            assertEquals(1, engine.requestBodies.size)
        }

    @Test
    fun whatsPopularIsAskedForAgainAfterFailing() =
        runTest(main) {
            val engine = RecordedEngine("rate-limited", status = 429)
            val viewModel = search(engine)
            viewModel.showStart()
            advanceUntilIdle()
            val asked = engine.requestBodies.size

            viewModel.showStart()
            advanceUntilIdle()

            assertTrue(
                viewModel.state.value.popular
                    .isEmpty(),
            )
            assertTrue(engine.requestBodies.size > asked)
        }

    @Test
    fun theBestMatchGetsItsArt() =
        runTest(main) {
            val viewModel = search(art = { ShowArt("backdrop-${it.id}", Logo.Image("logo-${it.id}")) })

            viewModel.typeEach("fri")
            advanceUntilIdle()

            val best = viewModel.state.value.best
            assertEquals(154587, best?.card?.id)
            assertEquals("backdrop-154587", best?.backdrop)
            assertEquals(Logo.Image("logo-154587"), best?.logo)
        }

    @Test
    fun aBestMatchWithoutArtShowsItsOwnPicture() =
        runTest(main) {
            val viewModel = search()

            viewModel.typeEach("fri")
            advanceUntilIdle()

            val best = viewModel.state.value.best
            assertEquals(Logo.None, best?.logo)
            assertEquals(best?.card?.art, best?.backdrop)
        }

    // Typing on often leaves the best match as it was, and its art is already there.
    @Test
    fun theSameBestMatchKeepsItsArt() =
        runTest(main) {
            var asked = 0
            val viewModel =
                search(
                    art = {
                        asked++
                        null
                    },
                )
            viewModel.typeEach("fri")
            advanceUntilIdle()

            viewModel.type('e')
            advanceUntilIdle()

            assertEquals(1, asked)
        }

    // A keyboard of the TV's own changes the text as it likes, such as by picking a suggested word.
    @Test
    fun theWholeTextCanChangeAtOnce() =
        runTest(main) {
            val engine = RecordedEngine("search")
            val viewModel = search(engine)

            viewModel.typeEach("fr")
            viewModel.edit("frieren")
            advanceUntilIdle()

            assertEquals("frieren", viewModel.state.value.query)
            assertTrue("\"search\":\"frieren\"" in engine.requestBodies.single())

            viewModel.edit("frieren")
            advanceUntilIdle()
            assertEquals(1, engine.requestBodies.size)

            viewModel.delete()
            assertEquals("friere", viewModel.state.value.query)
            viewModel.edit("")
            assertEquals(SearchResults.Idle, viewModel.state.value.results)
        }

    @Test
    fun theKeyboardsSearchKeyDoesntWaitForAPause() =
        runTest(main) {
            val engine = RecordedEngine("search")
            val viewModel = search(engine)
            viewModel.searchNow()
            viewModel.edit("frieren")

            viewModel.searchNow()
            advanceTimeBy(1)
            runCurrent()
            assertEquals(1, engine.requestBodies.size)
            advanceUntilIdle()

            // It's found already.
            viewModel.searchNow()
            advanceUntilIdle()
            assertEquals(1, engine.requestBodies.size)
        }
}

/** Keeps recent searches in memory, as the store keeps them in a file. */
internal class FakeRecentSearches(
    vararg searches: String,
) : RecentSearches {
    val saved = MutableStateFlow(searches.toList())
    override val searches = saved

    override suspend fun add(query: String) {
        saved.value = saved.value.withNewest(query)
    }
}

/**
 * Answers the request containing [late] a second later, even if it was given up on, as a slow connection might; every
 * other request at once.
 */
private class LateEngine(
    private val late: String,
) : HttpEngine {
    private val now = RecordedEngine("search")
    private val slow = RecordedEngine("search-country")
    var asked = 0

    override suspend fun execute(request: HttpRequest): HttpResponse {
        asked++
        val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
        if (late !in body) return now.execute(request)
        withContext(NonCancellable) { delay(1000) }
        return slow.execute(request)
    }

    override fun close() {}
}
