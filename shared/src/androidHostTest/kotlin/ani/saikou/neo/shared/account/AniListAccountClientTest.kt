package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.OfflineEngine
import ani.saikou.neo.shared.catalogue.RecordedEngine
import ani.saikou.neo.shared.catalogue.failure
import ani.saikou.neo.shared.library.EntryDetails
import ani.saikou.neo.shared.library.Library
import ani.saikou.neo.shared.library.LibraryProfile
import ani.saikou.neo.shared.library.LibraryShow
import ani.saikou.neo.shared.library.ScoreFormat
import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.http.HttpHeader
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class AniListAccountClientTest {
    private val token = AniListToken("the-token", 2_000_000_000)

    private fun clientFor(
        engine: HttpEngine,
        clock: CoroutineContext = Dispatchers.Default,
    ) = AniListAccountClient(
        ApolloClient
            .Builder()
            .serverUrl("https://anilist.test/graphql")
            .httpEngine(engine)
            .httpExposeErrorBody(true)
            .build(),
        clock,
    )

    @Test
    fun viewerReadsTheSignedInUser() =
        runTest {
            val result = clientFor(RecordedEngine("viewer")).viewer(token)

            assertEquals(
                AniListResult.Success(
                    AniListProfile(
                        5412345,
                        "Kemuri",
                        "https://anilist.co/user/5412345",
                        "https://s4.anilist.co/file/anilistcdn/user/avatar/large/b5412345.png",
                    ),
                ),
                result,
            )
        }

    @Test
    fun viewerSendsTheTokenAsABearerHeader() =
        runTest {
            val engine = HeaderEngine(RecordedEngine("viewer"))

            clientFor(engine).viewer(token)

            assertEquals(listOf("Bearer the-token"), engine.authorizations)
        }

    @Test
    fun aTokenAniListRefusesIsSignedOut() =
        runTest {
            for (status in listOf(400, 401, 403)) {
                val result = clientFor(RecordedEngine("viewer-invalid-token", status = status)).viewer(token)

                assertEquals(AniListResult.Failure(AniListError.SignedOut), result, "status $status")
            }
        }

    @Test
    fun aViewerQueryAniListRejectsIsNotSignedOut() =
        runTest {
            val result = clientFor(RecordedEngine("watch-list-bad-query", status = 400)).viewer(token)

            assertEquals(AniListResult.Failure(AniListError.Http(400)), result)
        }

    @Test
    fun noConnectionIsANetworkError() =
        runTest {
            val result = clientFor(OfflineEngine).viewer(token)

            assertIs<AniListError.Network>(assertIs<AniListResult.Failure>(result).error)
        }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun aCheckWithNoAnswerGivesUpAfterTenSeconds() =
        runTest {
            val result = clientFor(SilentEngine, StandardTestDispatcher(testScheduler)).viewer(token)

            assertIs<AniListError.Network>(assertIs<AniListResult.Failure>(result).error)
            assertEquals(10_000, currentTime)
        }

    @Test
    fun showEntryReadsTheEpisodesAndTheUsersEntry() =
        runTest {
            val engine = HeaderEngine(RecordedEngine("list-entry"))

            val result = clientFor(engine).showEntry(token, mediaId = 101)

            assertEquals(
                AniListResult.Success(
                    ShowEntry(
                        12,
                        ListEntry(
                            ListStatus.PAUSED,
                            4,
                            hasStartDate = true,
                            repeat = 1,
                            id = 555,
                            startedAt = EntryDate(2025, null, null),
                            score = 85,
                            notes = "Rewatch the finale",
                            private = true,
                            hidden = true,
                        ),
                        finished = true,
                        title = AnimeTitle("Romaji", "English", null),
                        malId = 4321,
                    ),
                ),
                result,
            )
            assertEquals(listOf("Bearer the-token"), engine.authorizations)
        }

    @Test
    fun aShowNotOnTheListHasNoEntry() =
        runTest {
            val result = clientFor(RecordedEngine("list-entry-none")).showEntry(token, mediaId = 101)

            assertEquals(AniListResult.Success(ShowEntry(null, null)), result)
        }

    // Read as not on the list, a change would reset its progress and a remove would leave it there.
    @Test
    fun aStatusTheAppDoesntKnowIsAnError() =
        runTest {
            val result = clientFor(RecordedEngine("list-entry-unknown")).showEntry(token, mediaId = 101)

            assertIs<AniListResult.Failure>(result)
        }

    // A maintenance or proxy page in place of AniList's answer means AniList isn't answering, so an update waits (#714).
    @Test
    fun aPageThatIsntJsonForAnUpdateIsAniListOutOfReach() =
        runTest {
            val engine = RecordedEngine("list-entry", change = { MAINTENANCE_PAGE })

            assertIs<AniListError.Network>(clientFor(engine).showEntry(token, mediaId = 101).failure())
            assertIs<AniListError.Network>(clientFor(engine).saveProgress(token, 101, ProgressUpdate(5, null, null)).failure())
        }

    // Other screens say what they said before.
    @Test
    fun aPageThatIsntJsonForTheLibraryIsStillUnexpected() =
        runTest {
            val engine = RecordedEngine("library", change = { MAINTENANCE_PAGE })

            assertIs<AniListError.Unexpected>(clientFor(engine).library(token, userId = 5412345).failure())
        }

    // AniList sometimes answers 200 with its error inside, and the status it gives there says what went wrong (#714).
    @Test
    fun anErrorInsideA200ForAnUpdateKeepsAniListsStatus() =
        runTest {
            val answers =
                mapOf(
                    """{"errors":[{"message":"Internal Server Error","status":500}],"data":null}""" to AniListError.Http(500),
                    """{"errors":[{"message":"Not Found.","status":404}],"data":{"Media":null}}""" to AniListError.Http(404),
                    VALIDATION_ERROR to AniListError.Http(400),
                    """{"errors":[{"message":"Invalid token","status":400}],"data":null}""" to AniListError.SignedOut,
                    """{"errors":[{"message":"Unauthorized.","status":401}],"data":null}""" to AniListError.SignedOut,
                    """{"errors":[{"message":"Too Many Requests.","status":429}],"data":null}""" to AniListError.RateLimited(60.seconds),
                )
            for ((body, error) in answers) {
                val engine = RecordedEngine("list-entry", change = { body })

                assertEquals(error, clientFor(engine).showEntry(token, mediaId = 101).failure(), body)
                assertEquals(error, clientFor(engine).saveProgress(token, 101, ProgressUpdate(5, null, null)).failure(), body)
            }
        }

    @Test
    fun anErrorInsideA200WithoutAStatusIsUnexpected() =
        runTest {
            val engine = RecordedEngine("list-entry", change = { """{"errors":[{"message":"Something broke"}],"data":null}""" })

            assertIs<AniListError.Unexpected>(clientFor(engine).showEntry(token, mediaId = 101).failure())
        }

    @Test
    fun saveProgressSendsOnlyWhatChanges() =
        runTest {
            val engine = RecordedEngine("save-progress")

            val result = clientFor(engine).saveProgress(token, mediaId = 101, ProgressUpdate(5, null, null))

            assertEquals(AniListResult.Success(Unit), result)
            val body = engine.requestBodies.single()
            assertTrue("\"mediaId\":101" in body && "\"progress\":5" in body, body)
            assertTrue(listOf("status", "startedAt", "completedAt", "repeat").none { "\"$it\"" in body }, body)
        }

    @Test
    fun saveProgressSetsTheStatusAndStartDate() =
        runTest {
            val engine = RecordedEngine("save-progress")

            clientFor(engine).saveProgress(token, mediaId = 101, ProgressUpdate(1, ListStatus.WATCHING, ListDate(2026, 11, 20)))

            val body = engine.requestBodies.single()
            assertTrue("\"status\":\"CURRENT\"" in body, body)
            assertTrue("\"startedAt\":{\"year\":2026,\"month\":11,\"day\":20}" in body, body)
        }

    @Test
    fun saveProgressTakesADateOffAndSetsPrivate() =
        runTest {
            val engine = RecordedEngine("save-progress")

            clientFor(engine).saveProgress(token, mediaId = 101, ProgressUpdate(1, null, null, clearStart = true, private = true))

            val body = engine.requestBodies.single()
            assertTrue("\"startedAt\":{\"year\":null,\"month\":null,\"day\":null}" in body, body)
            assertTrue("\"private\":true" in body && "\"completedAt\"" !in body, body)
        }

    @Test
    fun saveProgressSetsTheFinishDateAndRewatchCount() =
        runTest {
            val engine = RecordedEngine("save-progress")

            clientFor(engine).saveProgress(
                token,
                mediaId = 101,
                ProgressUpdate(12, ListStatus.COMPLETED, null, completedAt = ListDate(2026, 11, 20), repeat = 3),
            )

            val body = engine.requestBodies.single()
            assertTrue("\"status\":\"COMPLETED\"" in body && "\"repeat\":3" in body, body)
            assertTrue("\"completedAt\":{\"year\":2026,\"month\":11,\"day\":20}" in body, body)
            assertTrue("\"startedAt\"" !in body, body)
        }

    // ADR 0056: Undo puts every field back, and clears a date the change filled in.
    @Test
    fun restoreEntrySendsTheWholeEntryAndClearsMissingDates() =
        runTest {
            val engine = RecordedEngine("save-progress")
            val entry =
                ListEntry(
                    ListStatus.PLANNING,
                    0,
                    hasStartDate = false,
                    repeat = 2,
                    score = 70,
                    notes = "Later",
                    private = true,
                    hidden = true,
                    completedAt = EntryDate(2024, 3, 9),
                )

            val result = clientFor(engine).restoreEntry(token, mediaId = 101, entry)

            assertEquals(AniListResult.Success(Unit), result)
            val body = engine.requestBodies.single()
            assertTrue("\"status\":\"PLANNING\"" in body && "\"progress\":0" in body && "\"repeat\":2" in body, body)
            assertTrue(
                "\"scoreRaw\":70" in body && "\"notes\":\"Later\"" in body && "\"private\":true" in body && "\"hidden\":true" in body,
                body,
            )
            assertTrue("\"startedAt\":{\"year\":null,\"month\":null,\"day\":null}" in body, body)
            assertTrue("\"completedAt\":{\"year\":2024,\"month\":3,\"day\":9}" in body, body)
        }

    @Test
    fun removeEntryDeletesItByItsId() =
        runTest {
            val engine = RecordedEngine("delete-entry")

            val result = clientFor(engine).removeEntry(token, entryId = 555)

            assertEquals(AniListResult.Success(Unit), result)
            val body = engine.requestBodies.single()
            assertTrue("\"id\":555" in body && "DeleteMediaListEntry" in body, body)
        }

    @Test
    fun aTokenAniListRefusesForARemoveIsSignedOut() =
        runTest {
            val result = clientFor(RecordedEngine("viewer-invalid-token", status = 401)).removeEntry(token, 555)

            assertEquals(AniListResult.Failure(AniListError.SignedOut), result)
        }

    @Test
    fun aTokenAniListRefusesForAnUpdateIsSignedOut() =
        runTest {
            val result =
                clientFor(
                    RecordedEngine("viewer-invalid-token", status = 401),
                ).saveProgress(token, 101, ProgressUpdate(5, null, null))

            assertEquals(AniListResult.Failure(AniListError.SignedOut), result)
        }

    // The private entry, the entry without a show and the custom list's copy are left out.
    @Test
    fun continueListReadsWatchingAndRewatchingProgress() =
        runTest {
            val result = clientFor(RecordedEngine("continue-list")).continueList(token, userId = 5412345)

            assertEquals(
                AniListResult.Success(
                    listOf(
                        ListedProgress(animeId = 201, progress = 3, updatedAt = 1_700_000_300, episodeMinutes = 24, userId = 5412345),
                        ListedProgress(animeId = 203, progress = 5, updatedAt = null, episodeMinutes = null, userId = 5412345),
                        ListedProgress(animeId = 204, progress = 2, updatedAt = 1_700_000_200, episodeMinutes = 45, userId = 5412345),
                    ),
                ),
                result,
            )
        }

    @Test
    fun continueListAsksForTheUsersWatchingAndRewatchingAnime() =
        runTest {
            val recorded = RecordedEngine("continue-list")
            val engine = HeaderEngine(recorded)

            clientFor(engine).continueList(token, userId = 5412345)

            val body = recorded.requestBodies.single()
            assertTrue("\"userId\":5412345" in body, body)
            assertTrue("CURRENT" in body && "REPEATING" in body && "PLANNING" !in body, body)
            assertEquals(listOf("Bearer the-token"), engine.authorizations)
        }

    @Test
    fun aTokenAniListRefusesForTheContinueListIsSignedOut() =
        runTest {
            val result = clientFor(RecordedEngine("viewer-invalid-token", status = 401)).continueList(token, userId = 5412345)

            assertEquals(AniListResult.Failure(AniListError.SignedOut), result)
        }

    @Test
    fun watchListReadsWatchingAndPlanningShows() =
        runTest {
            val result = clientFor(RecordedEngine("watch-list")).watchList(token, userId = 5412345)

            assertEquals(
                AniListResult.Success(
                    listOf(
                        WatchListShow(
                            id = 101,
                            title = AnimeTitle(romaji = "Hoshi no Kaze", english = "Star Wind", native = "星の風"),
                            coverImageUrl = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx101.jpg",
                            status = WatchListStatus.WATCHING,
                            airing = true,
                        ),
                        WatchListShow(
                            id = 102,
                            title = AnimeTitle(romaji = "Aoi Mori", english = null, native = "青い森"),
                            coverImageUrl = null,
                            status = WatchListStatus.WATCHING,
                            airing = false,
                        ),
                        WatchListShow(
                            id = 103,
                            title = AnimeTitle(romaji = "Tsuki no Michi", english = "Moon Road", native = "月の道"),
                            coverImageUrl = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx103.jpg",
                            status = WatchListStatus.PLANNING,
                            airing = true,
                        ),
                        WatchListShow(
                            id = 104,
                            title = AnimeTitle(romaji = "Kumo no Ue", english = null, native = null),
                            coverImageUrl = null,
                            status = WatchListStatus.PLANNING,
                            airing = false,
                        ),
                    ),
                ),
                result,
            )
        }

    @Test
    fun watchListAsksForTheUsersWatchingAndPlanningAnime() =
        runTest {
            val engine = RecordedEngine("watch-list")

            clientFor(engine).watchList(token, userId = 5412345)

            val body = engine.requestBodies.single()
            assertTrue("\"userId\":5412345" in body, body)
            assertTrue("MediaListCollection" in body && "ANIME" in body, body)
            assertTrue("CURRENT" in body && "PLANNING" in body, body)
        }

    @Test
    fun watchListSendsTheTokenAsABearerHeader() =
        runTest {
            val engine = HeaderEngine(RecordedEngine("watch-list"))

            clientFor(engine).watchList(token, userId = 5412345)

            assertEquals(listOf("Bearer the-token"), engine.authorizations)
        }

    @Test
    fun anEmptyWatchListIsNoShows() =
        runTest {
            val result = clientFor(RecordedEngine("watch-list-empty")).watchList(token, userId = 5412345)

            assertEquals(AniListResult.Success(emptyList()), result)
        }

    @Test
    fun aTokenAniListRefusesForTheWatchListIsSignedOut() =
        runTest {
            for (status in listOf(400, 401, 403)) {
                val result = clientFor(RecordedEngine("viewer-invalid-token", status = status)).watchList(token, userId = 5412345)

                assertEquals(AniListResult.Failure(AniListError.SignedOut), result, "status $status")
            }
        }

    @Test
    fun aQueryAniListRejectsIsNotSignedOut() =
        runTest {
            val result = clientFor(RecordedEngine("watch-list-bad-query", status = 400)).watchList(token, userId = 5412345)

            assertEquals(AniListResult.Failure(AniListError.Http(400)), result)
        }

    @Test
    fun aRateLimitedWatchListSaysHowLongToWait() =
        runTest {
            val engine = RecordedEngine("rate-limited", status = 429, headers = listOf(HttpHeader("Retry-After", "30")))

            val result = clientFor(engine).watchList(token, userId = 5412345)

            assertEquals(AniListResult.Failure(AniListError.RateLimited(30.seconds)), result)
        }

    @Test
    fun libraryReadsTheProfileAndEveryStatusListInOneRequest() =
        runTest {
            val engine = HeaderEngine(RecordedEngine("library"))

            val result = clientFor(engine).library(token, userId = 5412345)

            assertEquals(listOf("Bearer the-token"), engine.authorizations)
            val library = assertIs<AniListResult.Success<Library>>(result).value
            assertEquals(
                LibraryProfile(
                    id = 5412345,
                    name = "Kemuri",
                    avatarUrl = "https://s4.anilist.co/file/anilistcdn/user/avatar/large/b5412345.png",
                    bannerUrl = "https://s4.anilist.co/file/anilistcdn/user/banner/b5412345.jpg",
                    scoreFormat = ScoreFormat.POINT_10_DECIMAL,
                    episodesWatched = 1284,
                    minutesWatched = 30816,
                ),
                library.profile,
            )
            // The custom list repeats a show, and an entry without its show is left out.
            assertEquals(
                listOf(
                    LibraryShow(
                        id = 101,
                        title = AnimeTitle(romaji = "Hoshi no Kaze", english = "Star Wind", native = "星の風"),
                        coverImageUrl = "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx101.jpg",
                        status = ListStatus.WATCHING,
                        progress = 9,
                        score = 8.5,
                        episodes = 12,
                        airing = true,
                        nextEpisode = 11,
                        nextAiringAt = 1796600000,
                        updatedAt = 1796500000,
                        details = EntryDetails(EntryDate(2026, 1, 16), null, rewatches = 2, private = true),
                    ),
                    LibraryShow(
                        id = 102,
                        title = AnimeTitle(romaji = "Aoi Mori", english = null, native = "青い森"),
                        coverImageUrl = null,
                        status = ListStatus.COMPLETED,
                        progress = 24,
                        score = 0.0,
                        episodes = 24,
                        airing = false,
                        nextEpisode = null,
                        nextAiringAt = null,
                        updatedAt = null,
                    ),
                    LibraryShow(
                        id = 103,
                        title = AnimeTitle(romaji = "Tsuki no Michi", english = "Moon Road", native = "月の道"),
                        coverImageUrl = null,
                        status = ListStatus.REWATCHING,
                        progress = 2,
                        score = 10.0,
                        episodes = null,
                        airing = false,
                        nextEpisode = null,
                        nextAiringAt = null,
                        updatedAt = 1796400000,
                    ),
                ),
                library.shows,
            )
        }

    @Test
    fun libraryAsksForTheUsersAnimeOnEveryList() =
        runTest {
            val engine = RecordedEngine("library")

            clientFor(engine).library(token, userId = 5412345)

            val body = engine.requestBodies.single()
            assertTrue("\"userId\":5412345" in body, body)
            assertTrue("MediaListCollection" in body && "Viewer" in body && "bannerImage" in body, body)
            assertTrue("status_in" !in body, body)
        }

    @Test
    fun anEmptyLibraryHasNoShowsAndThePlainProfile() =
        runTest {
            val result = clientFor(RecordedEngine("library-empty")).library(token, userId = 5412345)

            val library = assertIs<AniListResult.Success<Library>>(result).value
            assertEquals(LibraryProfile(5412345, "Kemuri", null, null, ScoreFormat.POINT_100, 0, 0), library.profile)
            assertEquals(emptyList(), library.shows)
        }

    @Test
    fun aLibraryAniListRefusesIsSignedOutAndOtherFailuresStayThemselves() =
        runTest {
            val refused = clientFor(RecordedEngine("viewer-invalid-token", status = 401)).library(token, userId = 5412345)
            val down = clientFor(RecordedEngine("watch-list-bad-query", status = 500)).library(token, userId = 5412345)

            assertEquals(AniListResult.Failure(AniListError.SignedOut), refused)
            assertEquals(AniListResult.Failure(AniListError.Http(500)), down)
        }
}

private const val MAINTENANCE_PAGE = "<!DOCTYPE html><html><body><h1>AniList is down for maintenance</h1></body></html>"

private const val VALIDATION_ERROR =
    """{"errors":[{"message":"validation","status":400,"validation":{"progress":["The progress may not be greater than 9999."]}}],""" +
        """"data":null}"""

/** A network that drops everything: the request is never answered. */
private object SilentEngine : HttpEngine {
    override suspend fun execute(request: HttpRequest): HttpResponse = awaitCancellation()

    override fun close() {}
}

/** Notes each request's Authorization header, then answers it with [engine]. */
private class HeaderEngine(
    private val engine: HttpEngine,
) : HttpEngine {
    val authorizations = mutableListOf<String>()

    override suspend fun execute(request: HttpRequest): HttpResponse {
        request.headers.filter { it.name.equals("Authorization", ignoreCase = true) }.forEach { authorizations += it.value }
        return engine.execute(request)
    }

    override fun close() {}
}
