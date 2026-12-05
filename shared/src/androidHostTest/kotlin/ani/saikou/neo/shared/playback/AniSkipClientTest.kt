package ani.saikou.neo.shared.playback

import ani.saikou.neo.shared.catalogue.OfflineEngine
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.test.runTest
import okio.Buffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class AniSkipClientTest {
    @Test
    fun asksByMalIdEpisodeAndTheStreamsLengthInSeconds() =
        runTest {
            val engine = AniSkipEngine("found")

            AniSkipClient(engine).skipTimes(malId = 21, episode = 1, lengthMs = 1_500_040)

            assertEquals(
                "https://api.aniskip.com/v2/skip-times/21/1?types%5B%5D=op&types%5B%5D=ed&episodeLength=1500.04",
                engine.urls.single(),
            )
        }

    @Test
    fun readsTheOpeningAndEnding() =
        runTest {
            val times = AniSkipClient(AniSkipEngine("found")).skipTimes(21, 1, 1_500_040)

            assertEquals(
                listOf(
                    Segment(SegmentKind.Opening, 28_783, 118_783),
                    Segment(SegmentKind.Ending, 1_387_996, 1_500_000),
                ),
                times,
            )
        }

    // AniSkip answers 404 when nobody has submitted times for an episode of that length.
    @Test
    fun anEpisodeWithNoTimesHasNone() =
        runTest {
            assertEquals(emptyList<Segment>(), AniSkipClient(AniSkipEngine("not-found", status = 404)).skipTimes(21, 1, 1_500_040))
        }

    @Test
    fun noConnectionHasNoTimes() =
        runTest {
            assertEquals(emptyList<Segment>(), AniSkipClient(OfflineEngine).skipTimes(21, 1, 1_500_040))
        }

    // A type it doesn't know, such as a mixed opening, is left out rather than shown as something else.
    @Test
    fun otherKindsOfTimesAreLeftOut() =
        runTest {
            val engine = AniSkipEngine("found") { it.replace("\"op\"", "\"mixed-op\"") }

            assertEquals(listOf(SegmentKind.Ending), AniSkipClient(engine).skipTimes(21, 1, 1_500_040).map { it.kind })
        }

    // The engine blocks, and Android stops network calls on the main thread.
    @Test
    fun asksOffTheCallersThread() =
        runTest {
            val engine = AniSkipEngine("found")

            AniSkipClient(engine).skipTimes(21, 1, 1_500_040)

            assertNotEquals(Thread.currentThread(), engine.threads.single())
        }
}

/** Answers with the recording [fixture] from `resources/aniskip`. */
private class AniSkipEngine(
    private val fixture: String,
    private val status: Int = 200,
    private val change: (String) -> String = { it },
) : HttpEngine {
    val urls = mutableListOf<String>()
    val threads = mutableListOf<Thread>()

    override suspend fun execute(request: HttpRequest): HttpResponse {
        urls += request.url
        threads += Thread.currentThread()
        val body = checkNotNull(javaClass.getResource("/aniskip/$fixture.json")) { "No fixture $fixture" }.readText()
        return HttpResponse
            .Builder(status)
            .body(Buffer().writeUtf8(change(body)))
            .build()
    }

    override fun close() {}
}
