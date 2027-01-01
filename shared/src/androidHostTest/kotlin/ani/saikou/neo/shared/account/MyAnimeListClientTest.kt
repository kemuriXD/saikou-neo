package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListError
import ani.saikou.neo.shared.catalogue.AniListResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class MyAnimeListClientTest {
    private val token = "mal-token"

    // What MyAnimeList answers a save with: the entry as it's now.
    private val savedAnswer = """{"status":"watching","score":0,"num_episodes_watched":1,"is_rewatching":false}"""
    private val server = MockWebServer()

    @BeforeTest
    fun start() = server.start()

    @AfterTest
    fun stop() = server.close()

    private fun client() = MyAnimeListClient(MyAnimeListClient.defaultClient, Dispatchers.Unconfined, server.url("/v2/").toString())

    private fun answer(
        status: Int,
        body: String,
    ) = server.enqueue(
        MockResponse
            .Builder()
            .code(status)
            .body(body)
            .build(),
    )

    private fun asked(): RecordedRequest = server.takeRequest()

    private fun form(): String = asked().body!!.utf8()

    @Test
    fun showReadsTheEpisodesAndTheUsersEntry() =
        runTest {
            answer(
                200,
                """{"id":21,"num_episodes":12,"status":"finished_airing","my_list_status":{"status":"on_hold",""" +
                    """"score":8,"num_episodes_watched":4,"is_rewatching":false,"updated_at":"x","start_date":"2025-01-02",""" +
                    """"num_times_rewatched":1}}""",
            )

            val result = client().show(token, malId = 21)

            assertEquals(
                AniListResult.Success(
                    ShowEntry(
                        12,
                        ListEntry(
                            ListStatus.PAUSED,
                            4,
                            hasStartDate = true,
                            repeat = 1,
                            hasFinishDate = false,
                            startedAt = EntryDate(2025, 1, 2),
                            score = 80,
                        ),
                        finished = true,
                        malId = 21,
                    ),
                ),
                result,
            )
            val request = asked()
            assertEquals("GET", request.method)
            assertEquals("/v2/anime/21?fields=num_episodes,status,my_list_status", request.target)
            assertEquals("Bearer mal-token", request.headers["Authorization"])
        }

    @Test
    fun eachStatusReadsAsTheAniListOne() =
        runTest {
            val cases =
                mapOf(
                    "\"watching\",\"is_rewatching\":false" to ListStatus.WATCHING,
                    "\"completed\",\"is_rewatching\":false" to ListStatus.COMPLETED,
                    "\"completed\",\"is_rewatching\":true" to ListStatus.REWATCHING,
                    "\"on_hold\",\"is_rewatching\":false" to ListStatus.PAUSED,
                    "\"dropped\",\"is_rewatching\":false" to ListStatus.DROPPED,
                    "\"plan_to_watch\",\"is_rewatching\":false" to ListStatus.PLANNING,
                )
            for ((status, expected) in cases) {
                val body = """{"num_episodes":0,"status":"currently_airing","my_list_status":{"status":$status,"num_episodes_watched":2}}"""

                answer(200, body)
                val show = assertIs<AniListResult.Success<ShowEntry>>(client().show(token, 1)).value

                assertEquals(expected, show.entry?.status, status)
                assertNull(show.episodes, "0 episodes is unknown")
                assertEquals(false, show.finished)
            }
        }

    @Test
    fun aShowNotOnTheListHasNoEntry() =
        runTest {
            answer(200, """{"num_episodes":24,"status":"finished_airing"}""")

            val result = client().show(token, 5)

            assertEquals(AniListResult.Success(ShowEntry(24, null, finished = true, malId = 5)), result)
        }

    @Test
    fun saveSendsTheUpdateAsAForm() =
        runTest {
            answer(200, savedAnswer)

            val result =
                client().save(
                    token,
                    malId = 21,
                    ProgressUpdate(12, ListStatus.COMPLETED, ListDate(2026, 1, 5), completedAt = ListDate(2026, 12, 6), repeat = 2),
                )

            assertEquals(AniListResult.Success(Unit), result)
            val request = asked()
            assertEquals("PATCH", request.method)
            assertEquals("/v2/anime/21/my_list_status", request.target)
            assertEquals("Bearer mal-token", request.headers["Authorization"])
            assertEquals(
                "num_watched_episodes=12&status=completed&is_rewatching=false&start_date=2026-01-05&finish_date=2026-12-06&num_times_rewatched=2",
                request.body!!.utf8(),
            )
        }

    @Test
    fun partDatesAreReadAsFarAsTheyGo() =
        runTest {
            answer(
                200,
                """{"num_episodes":12,"my_list_status":{"status":"completed","num_episodes_watched":12,""" +
                    """"start_date":"2024-05","finish_date":"2025"}}""",
            )

            val entry = assertIs<AniListResult.Success<ShowEntry>>(client().show(token, 21)).value.entry

            assertEquals(EntryDate(2024, 5, null), entry?.startedAt)
            assertEquals(EntryDate(2025, null, null), entry?.completedAt)
            assertEquals(true, entry?.hasFinishDate)
        }

    @Test
    fun restorePutsTheWholeEntryBack() =
        runTest {
            answer(200, savedAnswer)

            val result =
                client().restore(
                    token,
                    malId = 21,
                    ListEntry(
                        ListStatus.REWATCHING,
                        3,
                        hasStartDate = true,
                        repeat = 2,
                        startedAt = EntryDate(2024, 5, null),
                        score = 80,
                        notes = "mine",
                    ),
                )

            assertEquals(AniListResult.Success(Unit), result)
            val request = asked()
            assertEquals("PATCH", request.method)
            assertEquals("/v2/anime/21/my_list_status", request.target)
            // The score comes back with the entry, notes are never sent, and a date the change filled in is cleared.
            assertEquals(
                "status=completed&is_rewatching=true&num_watched_episodes=3&num_times_rewatched=2&start_date=2024-05&finish_date=&score=8",
                request.body!!.utf8(),
            )
        }

    @Test
    fun aRewatchIsCompletedWhileRewatching() =
        runTest {
            answer(200, savedAnswer)

            client().save(token, 21, ProgressUpdate(1, ListStatus.REWATCHING, null))

            assertEquals("num_watched_episodes=1&status=completed&is_rewatching=true", form())
        }

    @Test
    fun aDateTakenOffIsSentEmptyAndPrivateIsNot() =
        runTest {
            answer(200, savedAnswer)

            client().save(token, 21, ProgressUpdate(3, null, null, repeat = 1, clearStart = true, clearFinish = true, private = true))

            assertEquals("num_watched_episodes=3&start_date=&finish_date=&num_times_rewatched=1", form())
        }

    @Test
    fun progressAloneSendsOnlyTheEpisodes() =
        runTest {
            answer(200, savedAnswer)

            client().save(token, 21, ProgressUpdate(3, null, null))

            assertEquals("num_watched_episodes=3", form())
        }

    @Test
    fun eachOtherStatusIsSentAsMyAnimeListsName() =
        runTest {
            val cases =
                mapOf(
                    ListStatus.WATCHING to "watching",
                    ListStatus.PAUSED to "on_hold",
                    ListStatus.DROPPED to "dropped",
                    ListStatus.PLANNING to "plan_to_watch",
                )
            for ((status, name) in cases) {
                answer(200, savedAnswer)

                client().save(token, 21, ProgressUpdate(0, status, null))

                assertEquals("num_watched_episodes=0&status=$name&is_rewatching=false", form())
            }
        }

    @Test
    fun removeDeletesTheEntry() =
        runTest {
            answer(200, "[]")

            val result = client().remove(token, 21)

            assertEquals(AniListResult.Success(Unit), result)
            val request = asked()
            assertEquals("DELETE", request.method)
            assertEquals("/v2/anime/21/my_list_status", request.target)
        }

    @Test
    fun removingAShowThatIsNotOnTheListIsDone() =
        runTest {
            answer(404, "{\"error\":\"not_found\"}")

            assertEquals(AniListResult.Success(Unit), client().remove(token, 21))
        }

    @Test
    fun failuresReadAsAniListErrors() =
        runTest {
            answer(401, "{}")
            assertEquals(AniListResult.Failure(AniListError.SignedOut), client().show(token, 1))
            answer(429, "{}")
            assertIs<AniListError.RateLimited>(assertIs<AniListResult.Failure>(client().show(token, 1)).error)
            answer(400, """{"error":"invalid_parameters","message":""}""")
            assertEquals(AniListResult.Failure(AniListError.Http(400)), client().save(token, 1, ProgressUpdate(1, null, null)))
            answer(503, "")
            assertEquals(AniListResult.Failure(AniListError.Http(503)), client().remove(token, 1))
            answer(200, "<html>")
            assertIs<AniListError.Unexpected>(assertIs<AniListResult.Failure>(client().show(token, 1)).error)
            server.close()
            assertIs<AniListError.Network>(assertIs<AniListResult.Failure>(client().show(token, 1)).error)
        }

    @Test
    fun aHostileAnswerIsUnexpectedRatherThanACrash() =
        runTest {
            answer(200, "[".repeat(100_000))
            assertIs<AniListError.Unexpected>(assertIs<AniListResult.Failure>(client().show(token, 1)).error)
            answer(200, """{"num_episodes":1,"padding":"${"x".repeat(200_000)}"}""")
            assertIs<AniListError.Unexpected>(assertIs<AniListResult.Failure>(client().show(token, 1)).error)
            answer(200, """{"num_episodes":1,"related":[{"a":[[[{"b":1}]]]}],"my_list_status":{"status":"watching","extra":{"x":[1]}}}""")
            assertEquals(ListStatus.WATCHING, assertIs<AniListResult.Success<ShowEntry>>(client().show(token, 1)).value.entry?.status)
        }

    @Test
    fun aRedirectIsNotFollowed() =
        runTest {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(302)
                    .addHeader("Location", server.url("/elsewhere"))
                    .build(),
            )

            assertEquals(AniListResult.Failure(AniListError.Http(302)), client().save(token, 1, ProgressUpdate(1, null, null)))
            assertEquals(1, server.requestCount)
        }

    // A maintenance or proxy page on 200 never counts as saved (#714).
    @Test
    fun aSaveAnsweredWithAPageRatherThanTheEntryIsNotSaved() =
        runTest {
            val entry = ListEntry(ListStatus.WATCHING, 3, hasStartDate = true)
            for (body in listOf("<html>Down for maintenance</html>", "", "{}", "[]")) {
                answer(200, body)
                val saved = client().save(token, 1, ProgressUpdate(1, null, null))
                assertIs<AniListError.Unexpected>(assertIs<AniListResult.Failure>(saved).error, body)
                answer(200, body)
                assertIs<AniListError.Unexpected>(assertIs<AniListResult.Failure>(client().restore(token, 1, entry)).error, body)
            }
        }

    @Test
    fun aRemovalAnsweredWithAPageIsNotDone() =
        runTest {
            answer(200, "<html>Down for maintenance</html>")
            assertIs<AniListError.Unexpected>(assertIs<AniListResult.Failure>(client().remove(token, 1)).error)
            answer(404, "<html>Not here</html>")
            assertIs<AniListError.Unexpected>(assertIs<AniListResult.Failure>(client().remove(token, 1)).error)
            answer(200, "")
            assertEquals(AniListResult.Success(Unit), client().remove(token, 1))
        }

    // A 400 page from something in front of MyAnimeList isn't MyAnimeList refusing the change.
    @Test
    fun aBadRequestPageIsUnexpectedRatherThanABadRequest() =
        runTest {
            answer(400, "<html>Request Header Too Large</html>")
            val saved = client().save(token, 1, ProgressUpdate(1, null, null))
            assertIs<AniListError.Unexpected>(assertIs<AniListResult.Failure>(saved).error)
        }

    @Test
    fun aTokenThatCantBeAHeaderIsSignedOut() =
        runTest {
            assertEquals(AniListResult.Failure(AniListError.SignedOut), client().show("bad\ntoken", 1))
        }
}
