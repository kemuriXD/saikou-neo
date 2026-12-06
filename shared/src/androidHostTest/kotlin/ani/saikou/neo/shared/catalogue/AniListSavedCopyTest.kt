package ani.saikou.neo.shared.catalogue

import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AniListSavedCopyTest {
    @Test
    fun aRowAniListFailsOnComesFromItsLastGoodAnswer() =
        runTest {
            val engine = SwitchEngine(RecordedEngine("browse-trending"))
            val client = clientFor(engine, saved = MemorySavedResponses())
            val fresh = client.trending().success()

            engine.down = true
            val result = client.trending()

            assertIs<AniListResult.Success<AnimePage>>(result)
            assertTrue(result.saved)
            assertEquals(fresh.items, result.value.items)
        }

    @Test
    fun aFreshAnswerIsNotMarkedSaved() =
        runTest {
            val result = clientFor(RecordedEngine("browse-trending"), saved = MemorySavedResponses()).trending()

            assertIs<AniListResult.Success<AnimePage>>(result)
            assertFalse(result.saved)
        }

    @Test
    fun detailsAniListFailsOnComeFromTheLastGoodAnswer() =
        runTest {
            val engine = SwitchEngine(RecordedEngine("details"))
            val client = clientFor(engine, saved = MemorySavedResponses())
            val fresh = client.details(1).success()

            engine.down = true
            val result = client.details(1)

            assertIs<AniListResult.Success<AnimeDetails>>(result)
            assertTrue(result.saved)
            assertEquals(fresh, result.value)
        }

    // Continue watching asks for other shows once your list can't be read, so each card is kept on its own.
    @Test
    fun cardsAreSavedOneShowAtATime() =
        runTest {
            val engine = SwitchEngine(RecordedEngine("cards"))
            val client = clientFor(engine, saved = MemorySavedResponses())
            val fresh = client.cards(listOf(1000, 1001, 1002, 1003)).success()

            engine.down = true
            val result = client.cards(listOf(1002, 1000, 4242))

            assertIs<AniListResult.Success<List<AiredCard>>>(result)
            assertTrue(result.saved)
            assertEquals(fresh.filter { it.card.id in setOf(1000, 1002) }.toSet(), result.value.toSet())
        }

    @Test
    fun cardsNeverSentStillFail() =
        runTest {
            val engine = SwitchEngine(RecordedEngine("cards"))
            val client = clientFor(engine, saved = MemorySavedResponses())
            client.cards(listOf(1000)).success()

            engine.down = true

            assertIs<AniListResult.Failure>(client.cards(listOf(4242)))
        }

    @Test
    fun aShowNeverOpenedStillFails() =
        runTest {
            val engine = SwitchEngine(RecordedEngine("details"))
            val client = clientFor(engine, saved = MemorySavedResponses())
            client.details(1).success()

            engine.down = true

            assertIs<AniListResult.Failure>(client.details(2))
        }

    @Test
    fun aRefusedAnswerAlsoFallsBackToTheSavedCopy() =
        runTest {
            val saved = MemorySavedResponses()
            clientFor(RecordedEngine("browse-trending"), saved = saved).trending().success()

            val result = clientFor(RecordedEngine("rate-limited", status = 403), saved = saved).trending()

            assertIs<AniListResult.Success<AnimePage>>(result)
            assertTrue(result.saved)
        }

    @Test
    fun offlineStillFailsForTheNetworkWithASavedCopy() =
        runTest {
            val saved = MemorySavedResponses()
            clientFor(RecordedEngine("browse-trending"), saved = saved).trending().success()

            val result = clientFor(RecordedEngine("browse-trending"), saved = saved, isOnline = { false }).trending()

            assertIs<AniListError.Network>(assertIs<AniListResult.Failure>(result).error)
        }

    @Test
    fun searchIsNotSaved() =
        runTest {
            val saved = MemorySavedResponses()
            clientFor(RecordedEngine("search"), saved = saved).search("frieren").success()

            assertTrue(saved.entries.isEmpty())
        }

    @Test
    fun aSignedInTvSendsItsTokenWithCatalogueRequests() =
        runTest {
            val engine = HeaderEngine(RecordedEngine("browse-trending"))

            clientFor(engine, token = { "secret" }).trending().success()

            assertEquals(listOf<String?>("Bearer secret"), engine.authorizations)
        }

    @Test
    fun aSignedOutTvSendsNoToken() =
        runTest {
            val engine = HeaderEngine(RecordedEngine("browse-trending"))

            clientFor(engine, token = { null }).trending().success()

            assertEquals(listOf<String?>(null), engine.authorizations)
        }

    @Test
    fun aRefusedTokenIsTriedOnceWithout() =
        runTest {
            val engine = HeaderEngine(RecordedEngine("browse-trending"), refuseTokens = true)

            val client = clientFor(engine, token = { "revoked" })
            client.trending().success()
            client.popular().success()

            // Once refused, the token isn't sent again.
            assertEquals(listOf<String?>("Bearer revoked", null, null), engine.authorizations)
        }

    @Test
    fun aTokenRefusedWithA400IsTriedOnceWithout() =
        runTest {
            val engine = HeaderEngine(RecordedEngine("browse-trending"), refuseTokens = true, refusal = 400)

            clientFor(engine, token = { "revoked" }).trending().success()

            assertEquals(listOf<String?>("Bearer revoked", null), engine.authorizations)
        }

    @Test
    fun aBadQueryIsntSentAgainWithoutTheToken() =
        runTest {
            val engine = HeaderEngine(RecordedEngine("watch-list-bad-query", status = 400))

            assertIs<AniListResult.Failure>(clientFor(engine, token = { "secret" }).trending())

            assertEquals(listOf<String?>("Bearer secret"), engine.authorizations)
        }
}

/** Keeps saved answers in memory. */
internal class MemorySavedResponses : SavedResponses {
    val entries = mutableMapOf<String, String>()

    override suspend fun read(key: String): String? = entries[key]

    override suspend fun write(
        key: String,
        json: String,
    ) {
        entries[key] = json
    }
}

/** Answers with [up] until [down] is set, then fails like a dropped connection. */
private class SwitchEngine(
    private val up: HttpEngine,
) : HttpEngine {
    var down = false

    override suspend fun execute(request: HttpRequest): HttpResponse = if (down) OfflineEngine.execute(request) else up.execute(request)

    override fun close() {}
}

/** Notes each request's Authorization header. With [refuseTokens], a request with one gets a 401. */
private class HeaderEngine(
    private val answer: HttpEngine,
    private val refuseTokens: Boolean = false,
    private val refusal: Int = 401,
) : HttpEngine {
    val authorizations = mutableListOf<String?>()

    override suspend fun execute(request: HttpRequest): HttpResponse {
        val authorization = request.headers.firstOrNull { it.name.equals("Authorization", ignoreCase = true) }?.value
        authorizations += authorization
        if (refuseTokens && authorization != null) return RecordedEngine("viewer-invalid-token", status = refusal).execute(request)
        return answer.execute(request)
    }

    override fun close() {}
}
