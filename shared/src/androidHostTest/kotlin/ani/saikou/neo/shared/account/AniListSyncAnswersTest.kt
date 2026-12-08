package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AnimeTitle
import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okio.Buffer
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * What a watched episode waiting for AniList does with each kind of answer AniList, or something in front of it, gives
 * (#714). Only a change AniList refuses for what it says is dropped, and then the player says it wasn't saved.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AniListSyncAnswersTest {
    private val me = SignedInAccount(AniListProfile(1, "Kemuri", null), AniListToken("the-token", 2_000_000_000))
    private val title = AnimeTitle(romaji = "Romaji", english = null, native = null)
    private val watched = PendingProgress(101, 6, userId = 1)
    private val waiting = PendingProgress(202, 6, userId = 1)

    private class Answer(
        val status: Int,
        val body: String,
    )

    // Answers the read of each show and the save with what the test says, and AniList's own answer otherwise.
    private class AnswersEngine(
        private val read: (mediaId: Int) -> Answer = { ENTRY },
        private val save: Answer = SAVED,
    ) : HttpEngine {
        val saves: MutableList<String> = Collections.synchronizedList(mutableListOf())
        val requests: MutableList<String> = Collections.synchronizedList(mutableListOf())

        override suspend fun execute(request: HttpRequest): HttpResponse {
            val body = Buffer().also { request.body!!.writeTo(it) }.readUtf8()
            requests += body
            val answer =
                if ("SaveProgress" in body) {
                    saves += body
                    save
                } else {
                    read(Regex("\"mediaId\":(\\d+)").find(body)!!.groupValues[1].toInt())
                }
            return HttpResponse
                .Builder(answer.status)
                .body(Buffer().writeUtf8(answer.body))
                .build()
        }

        override fun close() {}
    }

    private class MemoryQueue(
        vararg waiting: PendingProgress,
    ) : SyncQueue {
        val items = linkedMapOf<Int, PendingProgress>().apply { waiting.forEach { put(it.animeId, it) } }

        override suspend fun all() = items.values.toList()

        override suspend fun put(pending: PendingProgress) {
            items[pending.animeId] = pending
        }

        override suspend fun remove(animeId: Int) {
            items.remove(animeId)
        }
    }

    private fun TestScope.sync(
        engine: HttpEngine,
        queue: SyncQueue,
    ): AniListSync {
        val apollo =
            ApolloClient
                .Builder()
                .serverUrl("https://anilist.test/graphql")
                .httpEngine(engine)
                .httpExposeErrorBody(true)
                .dispatcher(StandardTestDispatcher(testScheduler))
                .build()
        return AniListSync(backgroundScope, { me }, AniListAccountClient(apollo), queue, { ListDate(2026, 12, 8) }, now = { 1_800_000_000 })
    }

    // Watches episode 6 of show 101 in the player, and gives back what the notice said, or null with no notice.
    private suspend fun TestScope.watch(sync: AniListSync): NoticeChange? {
        val told = async { sync.notices.first() }
        runCurrent()
        sync.watching(101, 6, title)
        runCurrent()
        if (!told.isCompleted) {
            told.cancel()
            return null
        }
        return told.await().change
    }

    private val savedForLater = NoticeChange.SavedForLater(watched, replaced = null)

    @Test
    fun aPageThatIsntJsonKeepsTheEpisodeForLater() =
        runTest {
            val queue = MemoryQueue()
            val sync = sync(AnswersEngine(read = { MAINTENANCE_PAGE }), queue)

            assertEquals(savedForLater, watch(sync))
            assertEquals(listOf(watched), queue.all())
        }

    @Test
    fun aServerErrorInsideA200KeepsTheEpisodeForLater() =
        runTest {
            val queue = MemoryQueue()
            val sync = sync(AnswersEngine(read = { SERVER_ERROR_IN_200 }), queue)

            assertEquals(savedForLater, watch(sync))
            assertEquals(listOf(watched), queue.all())
        }

    @Test
    fun aServerErrorInsideA200ForTheSaveKeepsTheEpisodeForLater() =
        runTest {
            val queue = MemoryQueue()
            val sync = sync(AnswersEngine(save = SERVER_ERROR_IN_200), queue)

            assertEquals(savedForLater, watch(sync))
            assertEquals(listOf(watched), queue.all())
        }

    @Test
    fun aPageThatIsntJsonStopsTheRestOfTheQueueForThatTry() =
        runTest {
            val queue = MemoryQueue(waiting)
            val engine = AnswersEngine(read = { MAINTENANCE_PAGE })

            watch(sync(engine, queue))

            assertEquals(1, engine.requests.size)
            assertEquals(setOf(watched, waiting), queue.all().toSet())
        }

    // A show AniList can't find now waits, and doesn't hold up the other shows.
    @Test
    fun aShowAniListCantFindIsKeptAndTheRestStillGo() =
        runTest {
            val queue = MemoryQueue(waiting)
            val engine = AnswersEngine(read = { if (it == 101) NOT_FOUND else ENTRY })

            assertEquals(savedForLater, watch(sync(engine, queue)))

            assertEquals(1, engine.saves.size)
            assertEquals(listOf(watched), queue.all())
        }

    @Test
    fun aShowAniListCantFindInsideA200IsKeptToo() =
        runTest {
            val queue = MemoryQueue()
            val sync = sync(AnswersEngine(read = { NOT_FOUND_IN_200 }), queue)

            assertEquals(savedForLater, watch(sync))
            assertEquals(listOf(watched), queue.all())
        }

    @Test
    fun aServerErrorKeepsTheEpisodeAndStopsTheRest() =
        runTest {
            for (status in listOf(500, 502, 503)) {
                val queue = MemoryQueue(waiting)
                val engine = AnswersEngine(read = { Answer(status, "<html><body>Bad gateway</body></html>") })

                assertEquals(savedForLater, watch(sync(engine, queue)), "status $status")

                assertEquals(1, engine.requests.size, "status $status")
                assertEquals(setOf(watched, waiting), queue.all().toSet(), "status $status")
            }
        }

    @Test
    fun aRefusedTokenKeepsTheEpisodeForTheSameUser() =
        runTest {
            for (status in listOf(401, 403)) {
                val queue = MemoryQueue()
                val sync = sync(AnswersEngine(read = { Answer(status, INVALID_TOKEN) }), queue)

                assertEquals(savedForLater, watch(sync), "status $status")
                assertEquals(listOf(watched), queue.all(), "status $status")
            }
        }

    // AniList said what's wrong with the change itself, so it would never take it. The player says it wasn't saved.
    @Test
    fun aChangeAniListRefusesIsDroppedAndTheUserIsTold() =
        runTest {
            for (refusal in listOf(Answer(400, VALIDATION_ERROR), Answer(200, VALIDATION_ERROR))) {
                val queue = MemoryQueue()
                val sync = sync(AnswersEngine(save = refusal), queue)

                assertEquals(NoticeChange.NotSaved(6, watched = true), watch(sync), "status ${refusal.status}")
                assertEquals(emptyList(), queue.all(), "status ${refusal.status}")
            }
        }

    private companion object {
        val ENTRY =
            Answer(
                200,
                """{"data":{"Media":{"idMal":4321,"episodes":12,"status":"FINISHED",""" +
                    """"title":{"romaji":"Romaji","english":null,"native":null},""" +
                    """"mediaListEntry":{"id":555,"status":"CURRENT","progress":4,"repeat":0,"score":0,"notes":null,"private":false,""" +
                    """"hiddenFromStatusLists":false,"startedAt":{"year":2026,"month":null,"day":null},""" +
                    """"completedAt":{"year":null,"month":null,"day":null}}}}}""",
            )
        val SAVED = Answer(200, """{"data":{"SaveMediaListEntry":{"id":412345678}}}""")
        val MAINTENANCE_PAGE = Answer(200, "<!DOCTYPE html><html><body><h1>AniList is down for maintenance</h1></body></html>")
        val SERVER_ERROR_IN_200 = Answer(200, """{"errors":[{"message":"Internal Server Error","status":500}],"data":null}""")
        val NOT_FOUND = Answer(404, """{"errors":[{"message":"Not Found.","status":404}],"data":{"Media":null}}""")
        val NOT_FOUND_IN_200 = Answer(200, """{"errors":[{"message":"Not Found.","status":404}],"data":{"Media":null}}""")
        const val INVALID_TOKEN = """{"errors":[{"message":"Invalid token","status":400}],"data":null}"""
        const val VALIDATION_ERROR =
            """{"errors":[{"message":"validation","status":400,""" +
                """"validation":{"progress":["The progress may not be greater than 9999."]}}],"data":null}"""
    }
}
