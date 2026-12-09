package ani.saikou.neo.shared.catalogue

import ani.saikou.neo.shared.log.AppLog
import ani.saikou.neo.shared.log.LogLevel
import ani.saikou.neo.shared.log.RecordingSink
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ChiakiClientTest {
    private fun chiaki(
        status: Int = 200,
        page: String = "bakemonogatari",
    ) = SiteEngine("chiaki", status, "html") { page }

    @Test
    fun theOrderIsChiakisForTheShowsMalId() =
        runTest {
            val engine = chiaki()

            val order = ChiakiClient(engine).watchOrder(5081)!!

            assertEquals("https://chiaki.site/?/tools/watch_order/id/5081", engine.urls.single())
            assertEquals(
                "SaikouNeo",
                engine.requests
                    .single()
                    .headers
                    .single { it.name == "User-Agent" }
                    .value,
            )
            assertEquals(listOf(5081, 6948, 11597, 36725, 38971, 30514, 32268, 9260), order.map { it.malId })
        }

    @Test
    fun anEntryHasItsAniListIdAndDetails() =
        runTest {
            val order = ChiakiClient(chiaki()).watchOrder(5081)!!

            assertEquals(
                ChiakiEntry(
                    malId = 5081,
                    aniListId = 5081,
                    title = "Bakemonogatari",
                    format = "TV",
                    episodes = 15,
                    episodeMinutes = 25,
                    started = AirDate(2009, 7, 3),
                    kind = ChiakiKind.Main,
                    related = mapOf(6948 to "Summary", 11597 to "Sequel"),
                ),
                order.first(),
            )
        }

    @Test
    fun anEntryWithoutAnAniListIdKeepsItsPlace() =
        runTest {
            val recap = ChiakiClient(chiaki()).watchOrder(5081)!![1]

            assertEquals(6948, recap.malId)
            assertNull(recap.aniListId)
        }

    @Test
    fun recapsAndSideEntriesAreOptional() =
        runTest {
            val kinds = ChiakiClient(chiaki()).watchOrder(5081)!!.associate { it.malId to it.kind }

            // A recap in the main list, and a short recap special Chiaki greys out.
            assertEquals(ChiakiKind.Optional, kinds[6948])
            assertEquals(ChiakiKind.Optional, kinds[38971])
            assertEquals(ChiakiKind.Main, kinds[32268])
        }

    @Test
    fun musicVideosAndTrailersAreExtras() =
        runTest {
            val kinds = ChiakiClient(chiaki()).watchOrder(5081)!!.associate { it.malId to it.kind }

            assertEquals(ChiakiKind.Extra, kinds[36725])
            assertEquals(ChiakiKind.Extra, kinds[30514])
        }

    @Test
    fun datesAndTitlesReadAsWritten() =
        runTest {
            val order = ChiakiClient(chiaki()).watchOrder(5081)!!.associateBy { it.malId }

            // A range within one year names the year once, at its end.
            assertEquals(AirDate(2012, 1, 8), order.getValue(11597).started)
            assertEquals("Kizumonogatari I: Tekketsu-hen", order.getValue(9260).title)
            assertEquals("Movie", order.getValue(9260).format)
            assertEquals(63, order.getValue(9260).episodeMinutes)
        }

    @Test
    fun titlesKeepCharactersPastTheBasicPlane() {
        val order = chiakiWatchOrder(row(title = "Love &#10084;&#65039; &#x1F600; Live &amp; More"))

        assertEquals("Love ❤️ 😀 Live & More", order.single().title)
    }

    @Test
    fun aCapitalXHexEntityIsDecoded() {
        assertEquals("A 😀 title", chiakiWatchOrder(row(title = "&#X41; &#X1F600; title")).single().title)
    }

    @Test
    fun anEntityNamingNoCharacterDoesNotLoseThePage() {
        val order =
            chiakiWatchOrder(row(title = "Odd &#99999999999; &#xD800; title", related = """{"99999999999":"Sequel","2":"Prequel"}"""))

        assertEquals("Odd &#99999999999; &#xD800; title", order.single().title)
        assertEquals(mapOf(2 to "Prequel"), order.single().related)
    }

    private fun row(
        title: String,
        related: String = "{}",
    ) = """
        <table id="wo_list"><tbody>
        <tr data-id="1" data-anilist-id="1" data-type="1" data-eps="12" data-duration="1440" data-related='$related'>
            <td><span class="wo_title">$title</span><br>
            <span class="wo_meta">Jan 8, 2012 | TV | 12ep × 24min. | <span class="wo_rating">★8.00</span></span></td>
        </tr>
        </tbody></table>
        """.trimIndent()

    @Test
    fun aShowChiakiDoesNotListHasNoOrder() =
        runTest {
            assertNull(ChiakiClient(chiaki(page = "no-list")).watchOrder(1))
        }

    @Test
    fun whileRateLimitedThereIsNoOrder() =
        runTest {
            assertNull(ChiakiClient(chiaki(status = 429, page = "rate-limited")).watchOrder(5081))
        }

    @Test
    fun withoutAConnectionThereIsNoOrder() =
        runTest {
            assertNull(ChiakiClient(OfflineEngine).watchOrder(5081))
        }

    @Test
    fun anOrderIsKeptSoTheShowIsNotAskedForAgain() =
        runTest {
            val engine = chiaki()
            val client = ChiakiClient(engine)

            client.watchOrder(5081)
            client.watchOrder(5081)

            assertEquals(1, engine.urls.size)
        }

    @Test
    fun anotherShowInAKeptSeriesIsNotAskedFor() =
        runTest {
            val engine = chiaki()
            val client = ChiakiClient(engine)

            val series = client.watchOrder(5081)
            // Nisemonogatari is in Bakemonogatari's series, and Chiaki's order is the same for every show in it.
            assertEquals(series, client.watchOrder(11597))
            assertEquals(1, engine.urls.size)
        }

    @Test
    fun aSeriesOnTheShelfIsNotAskedFor() =
        runTest {
            val engine = chiaki()
            val shelf = MemoryShelf()
            ChiakiClient(engine, shelf = shelf).watchOrder(5081)

            // The app restarted: a new client, the same shelf.
            val order = ChiakiClient(engine, shelf = shelf).watchOrder(11597)

            assertEquals(8, order!!.size)
            assertEquals(1, engine.urls.size)
        }

    @Test
    fun noAnswerIsNotKept() =
        runTest {
            val engine = chiaki(status = 429, page = "rate-limited")
            val client = ChiakiClient(engine)

            client.watchOrder(5081)
            client.watchOrder(5081)

            assertEquals(2, engine.urls.size)
        }

    @Test
    fun aFailedCallIsLogged() =
        runTest {
            val sink = RecordingSink()
            AppLog.addSink(sink)
            try {
                ChiakiClient(chiaki(status = 429, page = "rate-limited")).watchOrder(5081)

                assertEquals(1, sink.lines.count { it.level == LogLevel.Warn && it.tag == "Chiaki" })
            } finally {
                AppLog.removeSink(sink)
            }
        }
}

/** A shelf in memory, as the store on disk behaves within a week. */
private class MemoryShelf : ChiakiShelf {
    private val kept = mutableListOf<List<ChiakiEntry>>()

    override suspend fun series(malId: Int): List<ChiakiEntry>? = kept.lastOrNull { order -> order.any { it.malId == malId } }

    override suspend fun keep(order: List<ChiakiEntry>) {
        kept += order
    }
}
