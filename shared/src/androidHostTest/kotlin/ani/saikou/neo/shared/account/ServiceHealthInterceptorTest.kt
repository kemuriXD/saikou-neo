package ani.saikou.neo.shared.account

import ani.saikou.neo.shared.catalogue.AniListClient
import ani.saikou.neo.shared.catalogue.RecordedEngine
import ani.saikou.neo.shared.catalogue.clientFor
import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.http.HttpHeader
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.test.runTest
import okio.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ServiceHealthInterceptorTest {
    private val health = ServiceHealth { 1_000L }

    private fun client(engine: HttpEngine): AniListClient {
        val apollo =
            ApolloClient
                .Builder()
                .serverUrl("https://anilist.test/graphql")
                .httpEngine(engine)
                .httpExposeErrorBody(true)
                .addInterceptor(ServiceHealthInterceptor(health))
                .build()
        return AniListClient(apollo)
    }

    @Test
    fun aGoodAnswerIsUp() =
        runTest {
            client(RecordedEngine("search")).search("frieren")

            assertEquals(ServiceState.Up, health.state(Service.ANILIST))
        }

    @Test
    fun aServerErrorIsDown() =
        runTest {
            client(RecordedEngine("search", status = 503)).search("frieren")

            assertEquals(ServiceState.Down(1_000), health.state(Service.ANILIST))
        }

    @Test
    fun aRateLimitIsReadWithItsRetryAfter() =
        runTest {
            client(RecordedEngine("rate-limited", status = 429, headers = listOf(HttpHeader("Retry-After", "30")))).search("frieren")

            assertEquals(ServiceState.RateLimited(until = 31_000), health.state(Service.ANILIST))
        }

    @Test
    fun aPageSentWithA200IsDown() =
        runTest {
            val page =
                object : HttpEngine {
                    override suspend fun execute(request: HttpRequest) =
                        HttpResponse.Builder(200).body(Buffer().writeUtf8("<html>Maintenance</html>")).build()

                    override fun close() {}
                }

            client(page).search("frieren")

            assertTrue(health.state(Service.ANILIST) is ServiceState.Down)
        }

    @Test
    fun aServerErrorInsideA200IsDown() =
        runTest {
            val error =
                object : HttpEngine {
                    override suspend fun execute(request: HttpRequest) =
                        HttpResponse
                            .Builder(200)
                            .body(Buffer().writeUtf8("""{"data":null,"errors":[{"message":"Internal Server Error","status":500}]}"""))
                            .build()

                    override fun close() {}
                }

            client(error).search("frieren")

            assertTrue(health.state(Service.ANILIST) is ServiceState.Down)
        }

    @Test
    fun noConnectionIsDown() =
        runTest {
            client(ani.saikou.neo.shared.catalogue.OfflineEngine).search("frieren")

            assertTrue(health.state(Service.ANILIST) is ServiceState.Down)
        }

    private fun budgeted(
        engine: HttpEngine,
        budget: RequestBudget,
    ) = AniListClient(
        ApolloClient
            .Builder()
            .serverUrl("https://anilist.test/graphql")
            .httpEngine(engine)
            .httpExposeErrorBody(true)
            .addHttpInterceptor(BudgetInterceptor(budget))
            .build(),
    )

    @Test
    fun everyRequestCountsAgainstTheBudget() =
        runTest {
            val budget = RequestBudget(limit = 2, now = { 0 })
            val client = budgeted(RecordedEngine("search"), budget)

            client.search("frieren")
            client.search("frieren")

            assertTrue(budget.waitTime() > kotlin.time.Duration.ZERO)
        }

    @Test
    fun aTooManyRequestsAnswerBlocksSendingForItsRetryAfter() =
        runTest {
            val budget = RequestBudget(limit = 100, now = { 0 })

            budgeted(
                RecordedEngine("rate-limited", status = 429, headers = listOf(HttpHeader("Retry-After", "45"))),
                budget,
            ).search("frieren")

            assertEquals(kotlin.time.Duration.parse("45s"), budget.waitTime())
        }
}
