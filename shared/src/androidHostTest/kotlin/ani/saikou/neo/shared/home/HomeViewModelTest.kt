package ani.saikou.neo.shared.home

import ani.saikou.neo.shared.account.ListedProgress
import ani.saikou.neo.shared.catalogue.AniZipClient
import ani.saikou.neo.shared.catalogue.AniZipEngine
import ani.saikou.neo.shared.catalogue.AnimeSeason
import ani.saikou.neo.shared.catalogue.ArtLibrary
import ani.saikou.neo.shared.catalogue.ArtSources
import ani.saikou.neo.shared.catalogue.FanartTvClient
import ani.saikou.neo.shared.catalogue.FanartTvEngine
import ani.saikou.neo.shared.catalogue.MemorySavedResponses
import ani.saikou.neo.shared.catalogue.OfflineEngine
import ani.saikou.neo.shared.catalogue.RecordedEngine
import ani.saikou.neo.shared.catalogue.SavedResponses
import ani.saikou.neo.shared.catalogue.SilentEngine
import ani.saikou.neo.shared.catalogue.TmdbClient
import ani.saikou.neo.shared.catalogue.card
import ani.saikou.neo.shared.catalogue.clientFor
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.exception.ApolloNetworkException
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val main: TestDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun useTestMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    // On the test's dispatcher, so no logo is still on its way once a test ends.
    private val aniZipEngine = AniZipEngine("mappings")
    private val aniZip = AniZipClient(aniZipEngine, main)

    private fun homeViewModel(
        engine: HttpEngine = HomeEngine(),
        aniZip: AniZipClient = this.aniZip,
        fanartTv: FanartTvClient = FanartTvClient(null, OfflineEngine, main),
        tmdb: TmdbClient = TmdbClient(null, OfflineEngine, main),
        now: Long = 1_793_300_000,
        history: WatchHistory? = null,
        yourList: YourList? = null,
        saved: SavedResponses? = null,
        isOnline: () -> Boolean = { true },
    ): HomeViewModel {
        val client = clientFor(engine, main, isOnline = isOnline, saved = saved)
        val library = ArtLibrary(ArtSources(client, aniZip, fanartTv, tmdb), CoroutineScope(main))
        return HomeViewModel(client, library, AnimeSeason.FALL, 2026, history, yourList) { now }
    }

    private val aniListRows = listOf(HomeRow.TRENDING, HomeRow.THIS_SEASON, HomeRow.POPULAR)

    @Test
    fun startsWithEveryAniListRowLoading() {
        val viewModel = homeViewModel()

        assertEquals(aniListRows.map { RowState.Loading }, aniListRows.map { viewModel.state.value.rows[it] })
    }

    // Without a history to read, Continue watching stays empty and the screen hides it.
    @Test
    fun continueWatchingIsEmptyFromTheStart() =
        runTest(main) {
            val viewModel = homeViewModel(RecordedEngine("browse-eight"))

            assertEquals(RowState.Loaded(emptyList()), viewModel.state.value.rows[HomeRow.CONTINUE_WATCHING])
            viewModel.settledSpotlight()
            assertEquals(RowState.Loaded(emptyList()), viewModel.state.value.rows[HomeRow.CONTINUE_WATCHING])
        }

    // Without progress, the spotlight offers Play rather than Resume.
    @Test
    fun theSpotlightComesWithoutProgress() =
        runTest(main) {
            val viewModel = homeViewModel(RecordedEngine("browse-eight"))

            viewModel.settledSpotlight()
            assertEquals(emptyMap(), viewModel.state.value.progress)
        }

    private fun progress(
        episode: Int,
        savedAt: Long,
        watched: Duration = 12.minutes,
    ) = WatchProgress(episode, watched, 24.minutes, null, savedAt)

    @Test
    fun partWatchedShowsAreListedMostRecentFirst() =
        runTest(main) {
            val history = FakeHistory(mapOf(1000 to progress(3, savedAt = 100), 1001 to progress(2, savedAt = 200)))
            val viewModel = homeViewModel(history = history)

            val rows = viewModel.settledRows()
            assertEquals(listOf(1001, 1000), assertIs<RowState.Loaded>(rows[HomeRow.CONTINUE_WATCHING]).items.map { it.id })
            assertEquals(mapOf(1000 to progress(3, savedAt = 100), 1001 to progress(2, savedAt = 200)), viewModel.state.value.progress)
        }

    @Test
    fun yourListShowsJoinContinueWatching() =
        runTest(main) {
            val history = FakeHistory(mapOf(1000 to progress(3, savedAt = 100)))
            val yourList = YourList { listOf(ListedProgress(1002, progress = 4, updatedAt = 200, episodeMinutes = 24)) }
            val viewModel = homeViewModel(history = history, yourList = yourList)

            val rows = viewModel.settledRows()
            assertEquals(listOf(1002, 1000), assertIs<RowState.Loaded>(rows[HomeRow.CONTINUE_WATCHING]).items.map { it.id })
            assertEquals(
                5,
                viewModel.state.value.progress
                    .getValue(1002)
                    .episode,
            )
        }

    // #761: until your list is read, Home has no place for a show to resume, so the spotlight says Play, not an old
    // episode from this TV. Once it's read, the spotlight and Continue watching both take the place that changed last.
    @Test
    fun theSpotlightWaitsForYourListBeforeNamingAnEpisode() =
        runTest(main) {
            val read = CompletableDeferred<List<ListedProgress>>()
            val history = FakeHistory(mapOf(1002 to progress(2, savedAt = 100)))
            val viewModel = homeViewModel(history = history, yourList = YourList { read.await() })

            viewModel.settledSpotlight()
            assertEquals(emptyMap(), viewModel.state.value.progress)
            assertEquals(RowState.Loading, viewModel.state.value.rows[HomeRow.CONTINUE_WATCHING])

            read.complete(listOf(ListedProgress(1002, progress = 9, updatedAt = 200, episodeMinutes = 24)))
            advanceUntilIdle()

            assertEquals(
                10,
                viewModel.state.value.progress
                    .getValue(1002)
                    .episode,
            )
            assertEquals(listOf(1002), assertIs<RowState.Loaded>(viewModel.state.value.rows[HomeRow.CONTINUE_WATCHING]).items.map { it.id })
        }

    @Test
    fun signingInReadsYourListAgain() =
        runTest(main) {
            var listed = emptyList<ListedProgress>()
            val viewModel = homeViewModel(history = FakeHistory(mapOf(1000 to progress(3, savedAt = 100))), yourList = YourList { listed })
            viewModel.settledRows()

            listed = listOf(ListedProgress(1002, progress = 4, updatedAt = 200, episodeMinutes = 24))
            viewModel.signedInAs(7)
            advanceUntilIdle()

            assertEquals(
                listOf(1002, 1000),
                assertIs<RowState.Loaded>(viewModel.state.value.rows[HomeRow.CONTINUE_WATCHING]).items.map { it.id },
            )
        }

    // Undo put a show back on the list from this TV (#478).
    @Test
    fun aForgottenListIsReadAgain() =
        runTest(main) {
            var listed = emptyList<ListedProgress>()
            val forgets = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
            val yourList =
                object : YourList {
                    override suspend fun shows() = listed

                    override val forgotten: Flow<Unit> = forgets
                }
            val viewModel = homeViewModel(history = FakeHistory(mapOf(1000 to progress(3, savedAt = 100))), yourList = yourList)
            viewModel.settledRows()

            listed = listOf(ListedProgress(1002, progress = 4, updatedAt = 200, episodeMinutes = 24))
            forgets.tryEmit(Unit)
            advanceUntilIdle()

            assertEquals(
                listOf(1002, 1000),
                assertIs<RowState.Loaded>(viewModel.state.value.rows[HomeRow.CONTINUE_WATCHING]).items.map { it.id },
            )
        }

    // Show 1001 has 10 episodes. Its last was watched here, then Undo put AniList back on Rewatching at 5 (#496).
    @Test
    fun aShowUndoPutsBackOnYourListReturnsAtItsNextEpisode() =
        runTest(main) {
            val history = FakeHistory(mapOf(1001 to progress(10, savedAt = 300, watched = 24.minutes)))
            var listed = emptyList<ListedProgress>()
            val forgets = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
            val yourList =
                object : YourList {
                    override suspend fun shows() = listed

                    override val forgotten: Flow<Unit> = forgets
                }
            val viewModel = homeViewModel(history = history, yourList = yourList)
            assertEquals(RowState.Loaded(emptyList()), viewModel.settledRows()[HomeRow.CONTINUE_WATCHING])

            listed = listOf(ListedProgress(1001, progress = 5, updatedAt = 317, episodeMinutes = 24))
            forgets.tryEmit(Unit)
            advanceUntilIdle()

            assertEquals(listOf(1001), assertIs<RowState.Loaded>(viewModel.state.value.rows[HomeRow.CONTINUE_WATCHING]).items.map { it.id })
            assertEquals(
                6,
                viewModel.state.value.progress
                    .getValue(1001)
                    .episode,
            )

            // After a restart.
            val restarted = homeViewModel(history = history, yourList = yourList)
            assertEquals(listOf(1001), assertIs<RowState.Loaded>(restarted.settledRows()[HomeRow.CONTINUE_WATCHING]).items.map { it.id })
            assertEquals(
                6,
                restarted.state.value.progress
                    .getValue(1001)
                    .episode,
            )
        }

    @Test
    fun signingOutLeavesOnlyThisTvsShows() =
        runTest(main) {
            var listed = listOf(ListedProgress(1002, progress = 4, updatedAt = 200, episodeMinutes = 24))
            val viewModel = homeViewModel(history = FakeHistory(mapOf(1000 to progress(3, savedAt = 100))), yourList = YourList { listed })
            viewModel.signedInAs(7)
            viewModel.settledRows()

            listed = emptyList()
            viewModel.signedInAs(null)
            advanceUntilIdle()

            assertEquals(listOf(1000), assertIs<RowState.Loaded>(viewModel.state.value.rows[HomeRow.CONTINUE_WATCHING]).items.map { it.id })
        }

    // Show 1001 has 10 episodes and 1000 has 12. Watching an episode that isn't the last to the end leaves more to watch.
    @Test
    fun finishedShowsAreLeftOut() =
        runTest(main) {
            val history =
                FakeHistory(
                    mapOf(
                        1001 to progress(10, savedAt = 300, watched = 23.minutes + 30.seconds),
                        1000 to progress(12, savedAt = 200),
                        1002 to progress(5, savedAt = 100, watched = 24.minutes),
                    ),
                )
            val viewModel = homeViewModel(history = history)

            val rows = viewModel.settledRows()
            assertEquals(listOf(1000, 1002), assertIs<RowState.Loaded>(rows[HomeRow.CONTINUE_WATCHING]).items.map { it.id })
            assertEquals(setOf(1000, 1002), viewModel.state.value.progress.keys)
            assertEquals(
                6,
                viewModel.state.value.progress
                    .getValue(1002)
                    .episode,
            )
        }

    @Test
    fun withNothingSavedContinueWatchingIsEmptyAndAniListIsntAsked() =
        runTest(main) {
            val engine = HomeEngine()
            val viewModel = homeViewModel(engine, history = FakeHistory())

            viewModel.settledSpotlight()
            assertEquals(RowState.Loaded(emptyList()), viewModel.settledRows()[HomeRow.CONTINUE_WATCHING])
            assertEquals(emptyMap(), viewModel.state.value.progress)
            assertEquals(0, engine.cardRequests)
        }

    @Test
    fun watchingAgainMovesAShowToTheFront() =
        runTest(main) {
            val history = FakeHistory(mapOf(1000 to progress(3, savedAt = 100), 1001 to progress(2, savedAt = 200)))
            val viewModel = homeViewModel(history = history)
            viewModel.settledRows()

            history.save(1000, progress(4, savedAt = 300))

            val row = viewModel.state.first { (it.rows[HomeRow.CONTINUE_WATCHING] as? RowState.Loaded)?.items?.first()?.id == 1000 }
            assertEquals(listOf(1000, 1001), (row.rows[HomeRow.CONTINUE_WATCHING] as RowState.Loaded).items.map { it.id })
            assertEquals(4, row.progress.getValue(1000).episode)
        }

    @Test
    fun continueWatchingLoadsWhenTriedAgainOnceOnline() =
        runTest(main) {
            val engine = SwitchableEngine()
            val viewModel = homeViewModel(engine, history = FakeHistory(mapOf(1000 to progress(3, savedAt = 100))))
            assertEquals(RowState.Failed, viewModel.settledRows()[HomeRow.CONTINUE_WATCHING])

            engine.online = true
            viewModel.retry()

            val rows = viewModel.settledRows()
            assertEquals(listOf(1000), assertIs<RowState.Loaded>(rows[HomeRow.CONTINUE_WATCHING]).items.map { it.id })
        }

    @Test
    fun homeIsOfflineWhenEveryRowFailsForTheNetwork() =
        runTest(main) {
            val viewModel = homeViewModel(OfflineEngine)

            viewModel.settledRows()
            assertTrue(viewModel.state.value.offline)
        }

    @Test
    fun whenAniListFailsHomeShowsTheSavedRows() =
        runTest(main) {
            val saved = MemorySavedResponses()
            val fresh = homeViewModel(saved = saved).apply { settledRows() }.state.value

            val viewModel = homeViewModel(OfflineEngine, saved = saved)

            viewModel.settledRows()
            val state = viewModel.state.value

            fun HomeState.cards() = aniListRows.map { assertIs<RowState.Loaded>(rows[it]).items }
            assertEquals(fresh.cards(), state.cards())
            assertTrue(state.saved)
            assertFalse(state.offline)
        }

    @Test
    fun freshRowsArentMarkedSaved() =
        runTest(main) {
            val viewModel = homeViewModel(saved = MemorySavedResponses())

            viewModel.settledRows()
            assertFalse(viewModel.state.value.saved)
        }

    @Test
    fun withNoConnectionHomeIsOfflineEvenWithSavedRows() =
        runTest(main) {
            val saved = MemorySavedResponses()
            homeViewModel(saved = saved).settledRows()

            val viewModel = homeViewModel(saved = saved, isOnline = { false })

            viewModel.settledRows()
            assertTrue(viewModel.state.value.offline)
            assertFalse(viewModel.state.value.saved)
        }

    @Test
    fun homeIsntOfflineWhileARowLoads() =
        runTest(main) {
            val viewModel = homeViewModel(TrendingOfflineEngine())

            viewModel.settledRows()
            assertFalse(viewModel.state.value.offline)
        }

    @Test
    fun tryingAgainOnceOnlineLoadsHome() =
        runTest(main) {
            val engine = SwitchableEngine()
            val viewModel = homeViewModel(engine)
            viewModel.settledRows()

            engine.online = true
            viewModel.retry()

            viewModel.settledSpotlight()
            assertFalse(viewModel.state.value.offline)
            aniListRows.forEach { assertIs<RowState.Loaded>(viewModel.state.value.rows[it]) }
        }

    // The rows wait in their places as when Home starts, so one answering first can't push the others off the top.
    @Test
    fun tryingAgainPutsTheRowsBackInTheirPlacesButStaysOfflineUntilOneLoads() =
        runTest(main) {
            val viewModel = homeViewModel(SwitchableEngine())
            viewModel.settledRows()

            viewModel.retry()

            aniListRows.forEach { assertEquals(RowState.Loading, viewModel.state.value.rows[it]) }
            assertEquals(RowState.Loaded(emptyList()), viewModel.state.value.rows[HomeRow.CONTINUE_WATCHING])
            assertTrue(viewModel.state.value.offline)
            viewModel.settledRows()
            assertTrue(viewModel.state.value.offline)
        }

    @Test
    fun whileOfflineHomeTriesAgainEveryThirtySeconds() =
        runTest(main) {
            val engine = SwitchableEngine()
            val viewModel = homeViewModel(engine)
            viewModel.settledRows()
            viewModel.watchOffline(true)

            advanceTimeBy(30_001)
            assertEquals(6, engine.requests)
            engine.online = true
            advanceTimeBy(29_999)
            assertTrue(viewModel.state.value.offline)
            advanceTimeBy(2)

            viewModel.settledSpotlight()
            assertFalse(viewModel.state.value.offline)
            viewModel.watchOffline(false)
        }

    @Test
    fun homeOnlyTriesAgainWhileTheOfflineScreenIsShown() =
        runTest(main) {
            val engine = SwitchableEngine()
            val viewModel = homeViewModel(engine)
            viewModel.settledRows()

            advanceTimeBy(120_000)
            assertEquals(3, engine.requests)
        }

    @Test
    fun loadsTheRowsInOrder() =
        runTest(main) {
            val viewModel = homeViewModel()

            val rows = viewModel.settledRows()
            assertEquals(HomeRow.entries, rows.keys.toList())
            aniListRows.map(rows::getValue).forEach { assertEquals(195516, assertIs<RowState.Loaded>(it).items.first().id) }
        }

    @Test
    fun thisSeasonAsksForTheGivenSeason() =
        runTest(main) {
            val engine = RecordedEngine("browse-trending")
            val client = clientFor(engine, main)
            HomeViewModel(
                client,
                ArtLibrary(
                    ArtSources(client, aniZip, FanartTvClient(null, OfflineEngine, main), TmdbClient(null, OfflineEngine, main)),
                    CoroutineScope(main),
                ),
                AnimeSeason.SPRING,
                2027,
            ).settledRows()

            assertTrue(engine.requestBodies.any { "\"season\":\"SPRING\"" in it && "\"seasonYear\":2027" in it })
        }

    @Test
    fun aFailedRowDoesNotStopTheOthers() =
        runTest(main) {
            val viewModel = homeViewModel(SeasonOfflineEngine())

            val rows = viewModel.settledRows()
            assertIs<RowState.Loaded>(rows[HomeRow.TRENDING])
            assertEquals(RowState.Failed, rows[HomeRow.THIS_SEASON])
            assertIs<RowState.Loaded>(rows[HomeRow.POPULAR])
        }

    @Test
    fun theSpotlightFeaturesTheFirstSixTrendingShows() =
        runTest(main) {
            val viewModel = homeViewModel(RecordedEngine("browse-eight"))

            val spotlight = viewModel.settledSpotlight()
            val trending = assertIs<RowState.Loaded>(viewModel.state.value.rows[HomeRow.TRENDING]).items
            assertEquals(8, trending.size)
            assertEquals(trending.take(6), spotlight.shows)
            assertEquals(0, spotlight.index)
        }

    @Test
    fun theSpotlightUsesTheNextRowWhenTrendingFails() =
        runTest(main) {
            val viewModel = homeViewModel(TrendingOfflineEngine())

            val spotlight = viewModel.settledSpotlight()
            assertEquals(RowState.Failed, viewModel.state.value.rows[HomeRow.TRENDING])
            assertEquals(assertIs<RowState.Loaded>(viewModel.state.value.rows[HomeRow.THIS_SEASON]).items.take(6), spotlight.shows)
        }

    @Test
    fun noRowsMeansNoSpotlight() =
        runTest(main) {
            val viewModel = homeViewModel(OfflineEngine)

            viewModel.settledRows()
            assertNull(viewModel.state.value.spotlight)
        }

    @Test
    fun eachFeaturedShowGetsItsLogo() =
        runTest(main) {
            val viewModel = homeViewModel(fanartTv = FanartTvClient("test-project-key", FanartTvEngine("tv"), main))

            val spotlight = viewModel.state.first { it.spotlight?.logos?.size == 2 }.spotlight!!
            val logo = Logo.Image("https://assets.fanart.tv/fanart/sakamoto-days-66866dc54d0e7.png")
            spotlight.shows.forEach { assertEquals(logo, spotlight.logo(it.id)) }
        }

    @Test
    fun aShowWithoutALogoSaysSo() =
        runTest(main) {
            val viewModel = homeViewModel(aniZip = AniZipClient(OfflineEngine, main))

            val spotlight = viewModel.state.first { it.spotlight?.logos?.size == 2 }.spotlight!!
            assertEquals(Logo.None, spotlight.logo(spotlight.shows.first().id))
        }

    @Test
    fun eachFeaturedShowIsShownOverItsFanArt() =
        runTest(main) {
            val viewModel = homeViewModel()

            val spotlight = viewModel.state.first { it.spotlight?.logos?.size == 2 }.spotlight!!
            val fanArt = "https://artworks.thetvdb.com/banners/v4/series/423732/backgrounds/6654700131bab.jpg"
            spotlight.shows.forEach { assertEquals(fanArt, spotlight.backdrop(it)) }
        }

    // So the art fades in once, rather than AniList's first and then the fan art.
    @Test
    fun theBackdropWaitsForAniZip() =
        runTest(main) {
            val viewModel = homeViewModel(aniZip = AniZipClient(SilentEngine, main))

            val spotlight = viewModel.settledSpotlight()
            assertNull(spotlight.backdrop(spotlight.show))
        }

    @Test
    fun aShowWithoutFanArtIsShownOverItsSeriesFanArt() =
        runTest(main) {
            val aniZip = AniZipClient(AniZipEngine("mappings-unknown", byId = mapOf(21175 to "mappings-second-season")), main)
            val viewModel = homeViewModel(aniZip = aniZip)

            val spotlight = viewModel.state.first { it.spotlight?.logos?.size == 2 }.spotlight!!
            assertEquals(
                "https://artworks.thetvdb.com/banners/v4/series/377543/backgrounds/609cba7794bab.jpg",
                spotlight.backdrop(spotlight.show),
            )
        }

    @Test
    fun aShowWithoutAniZipFanArtIsShownOverFanartTvs() =
        runTest(main) {
            val aniZip = AniZipClient(AniZipEngine("mappings-movie"), main)
            val fanartTv = FanartTvClient("test-project-key", FanartTvEngine("movie"), main)
            val viewModel = homeViewModel(aniZip = aniZip, fanartTv = fanartTv)

            val spotlight = viewModel.state.first { it.spotlight?.logos?.size == 2 }.spotlight!!
            assertEquals("https://assets.fanart.tv/fanart/spirited-away-50f0c9c556cad.jpg", spotlight.backdrop(spotlight.show))
        }

    @Test
    fun withoutFanArtTheBackdropIsTheBanner() =
        runTest(main) {
            val viewModel = homeViewModel(aniZip = AniZipClient(OfflineEngine, main))

            val spotlight = viewModel.state.first { it.spotlight?.logos?.size == 2 }.spotlight!!
            assertEquals(spotlight.show.bannerImageUrl, spotlight.backdrop(spotlight.show))
            assertTrue(spotlight.show.bannerImageUrl!!.startsWith("https://s4.anilist.co/"))
        }

    @Test
    fun restingOnACardFindsItsArt() =
        runTest(main) {
            val viewModel = homeViewModel(fanartTv = FanartTvClient("test-project-key", FanartTvEngine("tv"), main))
            viewModel.settledRows()

            viewModel.rest(card(424242, "Rested on"))
            advanceTimeBy(REST - 1.milliseconds)
            assertTrue(aniZipEngine.urls.none { "=424242" in it })

            assertEquals(
                Logo.Image("https://assets.fanart.tv/fanart/sakamoto-days-66866dc54d0e7.png"),
                viewModel.state
                    .first {
                        it.rested?.logo is Logo.Image
                    }.rested
                    ?.logo,
            )
            assertEquals(1, aniZipEngine.urls.count { "=424242" in it })
        }

    @Test
    fun cardsFocusPassesOverAreNotAskedAbout() =
        runTest(main) {
            val viewModel = homeViewModel()
            viewModel.settledRows()

            viewModel.rest(card(424242, "Passed over"))
            advanceTimeBy(REST / 2)
            viewModel.rest(card(434343, "Rested on"))
            advanceUntilIdle()

            assertTrue(aniZipEngine.urls.none { "=424242" in it })
            assertEquals(1, aniZipEngine.urls.count { "=434343" in it })
        }

    // The screen can name the show at once, and its art follows.
    @Test
    fun theRestedShowComesBeforeItsArtAndStaysUntilTheNextOne() =
        runTest(main) {
            val viewModel = homeViewModel(fanartTv = FanartTvClient("test-project-key", FanartTvEngine("tv"), main))
            viewModel.settledRows()
            val first = card(424242, "Rested on")

            viewModel.rest(first)
            assertEquals(RestedShow(first), viewModel.state.first { it.rested != null }.rested)
            val withArt = viewModel.state.first { it.rested?.logo is Logo.Image }.rested

            viewModel.rest(card(434343, "On the way"))
            assertEquals(withArt, viewModel.state.value.rested)
        }

    @Test
    fun leavingTheRowsForgetsTheRestedShow() =
        runTest(main) {
            val viewModel = homeViewModel(fanartTv = FanartTvClient("test-project-key", FanartTvEngine("tv"), main))
            viewModel.rest(card(424242, "Rested on"))
            viewModel.state.first { it.rested?.logo is Logo.Image }

            viewModel.rest(null)

            assertNull(viewModel.state.value.rested)
        }

    @Test
    fun eachFeaturedShowGetsItsStory() =
        runTest(main) {
            val viewModel = homeViewModel()

            val spotlight = viewModel.state.first { it.spotlight?.synopses?.isNotEmpty() == true }.spotlight!!
            val story = spotlight.synopses.getValue(195516)
            assertTrue(story.startsWith("In the aftermath of the Shi Clan"))
            // Only the story: the source credit is for the Details screen.
            assertTrue("Crunchyroll" !in story)
            // A preview of a few lines, so its paragraphs run on rather than leave half-empty lines.
            assertTrue('\n' !in story)
            assertTrue("investigating its true nature. Meanwhile, Jinshi" in story)
        }

    // The first show's next episode is out within a day. The second has none and isn't in the top 10 rated, so it's
    // featured for its place in Trending.
    @Test
    fun eachFeaturedShowSaysWhyItsFeatured() =
        runTest(main) {
            val viewModel = homeViewModel()

            val spotlight = viewModel.state.first { it.spotlight?.reasons?.isNotEmpty() == true }.spotlight!!
            assertEquals(FeaturedReason.NewEpisode(1_793_368_800), spotlight.reasons[195516])
            assertEquals(FeaturedReason.Trending(2), spotlight.reasons[195539])
        }

    @Test
    fun anEpisodeMoreThanAWeekAwayIsntAReason() =
        runTest(main) {
            val viewModel = homeViewModel(now = 1_792_000_000)

            val spotlight = viewModel.state.first { it.spotlight?.reasons?.isNotEmpty() == true }.spotlight!!
            assertEquals(FeaturedReason.Trending(1), spotlight.reasons[195516])
        }

    // The screen waits for these before showing the first show, whether they came or not.
    @Test
    fun theSpotlightSaysOnceItsDetailsHaveAnswered() =
        runTest(main) {
            val viewModel = homeViewModel()

            assertFalse(viewModel.settledSpotlight().detailsLoaded)
            assertTrue(
                viewModel.state
                    .first { it.spotlight?.detailsLoaded == true }
                    .spotlight!!
                    .synopses
                    .isNotEmpty(),
            )
        }

    @Test
    fun theSpotlightsDetailsCountAsAnsweredWhenTheyFail() =
        runTest(main) {
            val viewModel = homeViewModel(HomeEngine(synopsesOffline = true))

            viewModel.state.first { it.spotlight?.detailsLoaded == true }
        }

    @Test
    fun noStoriesWhenTheyFailToLoad() =
        runTest(main) {
            val viewModel = homeViewModel(HomeEngine(synopsesOffline = true))

            viewModel.state.first { it.spotlight?.logos?.size == 2 }
            assertEquals(
                emptyMap(),
                viewModel.state.value.spotlight!!
                    .synopses,
            )
        }

    @Test
    fun theSpotlightMovesOnEveryEightSecondsAndWrapsAround() =
        runTest(main) {
            val viewModel = homeViewModel()
            viewModel.settledSpotlight()

            viewModel.whileWatching {
                advanceTimeBy(7_999)
                assertEquals(
                    0,
                    viewModel.state.value.spotlight!!
                        .index,
                )
                advanceTimeBy(2)
                assertEquals(
                    1,
                    viewModel.state.value.spotlight!!
                        .index,
                )
                advanceTimeBy(8_000)
                assertEquals(
                    0,
                    viewModel.state.value.spotlight!!
                        .index,
                )
            }
        }

    @Test
    fun theSpotlightStaysPutWhileOutOfView() =
        runTest(main) {
            val viewModel = homeViewModel()
            viewModel.settledSpotlight()
            viewModel.whileWatching { advanceTimeBy(5_000) }

            advanceTimeBy(60_000)
            assertEquals(
                0,
                viewModel.state.value.spotlight!!
                    .index,
            )
            // Back in view, it waits a full 8 seconds again.
            viewModel.whileWatching { advanceTimeBy(7_999) }
            assertEquals(
                0,
                viewModel.state.value.spotlight!!
                    .index,
            )
        }

    @Test
    fun pickingAShowStopsTheSpotlightMoving() =
        runTest(main) {
            val viewModel = homeViewModel()
            viewModel.settledSpotlight()

            viewModel.whileWatching {
                viewModel.pick(1)
                advanceTimeBy(60_000)
            }

            assertEquals(
                1,
                viewModel.state.value.spotlight!!
                    .index,
            )
        }
}

/** Waits until no row is loading. */
private suspend fun HomeViewModel.settledRows() = state.first { state -> RowState.Loading !in state.rows.values }.rows

/** Runs [block] with the spotlight in view, then out of view, as the test's clock runs until no timer is left. */
private suspend fun HomeViewModel.whileWatching(block: suspend () -> Unit) {
    watchSpotlight(true)
    try {
        block()
    } finally {
        watchSpotlight(false)
    }
}

/**
 * Answers the spotlight's synopses request with its recording, or fails it, a show's series with Dragon Ball Super, and
 * every row with the trending page.
 */
private class HomeEngine(
    private val synopsesOffline: Boolean = false,
) : HttpEngine {
    private val rows = RecordedEngine("browse-trending")
    private val synopses = RecordedEngine("synopses")
    private val parents = RecordedEngine("relations")
    private val cards = RecordedEngine("cards")
    val cardRequests get() = cards.requestBodies.size

    override suspend fun execute(request: HttpRequest): HttpResponse {
        val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
        if ("AnimeCards" in body) return cards.execute(request)
        if ("AnimeRelations" in body) return parents.execute(request)
        if ("AnimeSynopses" !in body) return rows.execute(request)
        if (synopsesOffline) throw ApolloNetworkException("Unable to resolve host")
        return synopses.execute(request)
    }

    override fun close() {}
}

/** A history kept in memory, starting with [saved]. */
internal class FakeHistory(
    saved: Map<Int, WatchProgress> = emptyMap(),
) : WatchHistory {
    override val shows = MutableStateFlow(saved)

    override fun save(
        animeId: Int,
        progress: WatchProgress,
    ) {
        shows.update { it + (animeId to progress) }
    }

    override fun forget(animeId: Int) {
        shows.update { it - animeId }
    }
}

/** Waits for the rows to load and the spotlight to be chosen from them. */
private suspend fun HomeViewModel.settledSpotlight() = state.first { it.spotlight != null }.spotlight!!

/** Fails every request as if offline, until [online], then answers with the trending page. Counts the requests. */
private class SwitchableEngine : HttpEngine {
    private val recorded = HomeEngine()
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

/** Fails the trending request as if the connection dropped, and answers the rest. */
private class TrendingOfflineEngine : HttpEngine {
    private val recorded = RecordedEngine("browse-trending")

    override suspend fun execute(request: HttpRequest): HttpResponse {
        val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
        if ("TRENDING_DESC" in body) throw ApolloNetworkException("Unable to resolve host")
        return recorded.execute(request)
    }

    override fun close() {}
}

/** Fails the season request as if the connection dropped, and answers the rest. */
private class SeasonOfflineEngine : HttpEngine {
    private val recorded = RecordedEngine("browse-trending")

    override suspend fun execute(request: HttpRequest): HttpResponse {
        val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
        if ("\"season\"" in body) throw ApolloNetworkException("Unable to resolve host")
        return recorded.execute(request)
    }

    override fun close() {}
}
