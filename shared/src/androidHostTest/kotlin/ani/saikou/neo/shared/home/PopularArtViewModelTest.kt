package ani.saikou.neo.shared.home

import ani.saikou.neo.shared.catalogue.AniZipClient
import ani.saikou.neo.shared.catalogue.AniZipEngine
import ani.saikou.neo.shared.catalogue.ArtLibrary
import ani.saikou.neo.shared.catalogue.ArtSources
import ani.saikou.neo.shared.catalogue.FanartTvClient
import ani.saikou.neo.shared.catalogue.OfflineEngine
import ani.saikou.neo.shared.catalogue.RecordedEngine
import ani.saikou.neo.shared.catalogue.TmdbClient
import ani.saikou.neo.shared.catalogue.clientFor
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class PopularArtViewModelTest {
    private val main: TestDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    /** Online once [online] is, and how many times the list was asked for. */
    private class Catalogue : HttpEngine {
        var online = false
        var asked = 0
        private val recorded = RecordedEngine("browse-trending")

        override suspend fun execute(request: HttpRequest): HttpResponse {
            asked++
            return (if (online) recorded else OfflineEngine).execute(request)
        }
    }

    private val catalogue = Catalogue()

    private fun popularArt(): PopularArtViewModel {
        val client = clientFor(catalogue, main)
        val sources =
            ArtSources(
                client,
                AniZipClient(AniZipEngine("mappings"), main),
                FanartTvClient(null, OfflineEngine, main),
                TmdbClient(null, OfflineEngine, main),
            )
        return PopularArtViewModel(client, ArtLibrary(sources, CoroutineScope(main)))
    }

    @Test
    fun nothingIsLookedUpUntilAScreenNeedsIt() =
        runTest(main) {
            val art = popularArt()
            advanceUntilIdle()

            assertEquals(0, catalogue.asked)
            assertNull(art.picture.value)
        }

    @Test
    fun theTopShowsArtIsFoundOnceForEveryScreen() =
        runTest(main) {
            catalogue.online = true
            val art = popularArt()
            art.load()
            art.load()
            advanceUntilIdle()
            assertNotNull(art.picture.value)

            val asked = catalogue.asked
            art.load()
            advanceUntilIdle()
            assertEquals(asked, catalogue.asked)
        }

    @Test
    fun withNothingFoundTheNextScreenLooksAgain() =
        runTest(main) {
            val art = popularArt()
            art.load()
            advanceUntilIdle()
            assertNull(art.picture.value)

            catalogue.online = true
            art.load()
            advanceUntilIdle()
            assertNotNull(art.picture.value)
        }
}
