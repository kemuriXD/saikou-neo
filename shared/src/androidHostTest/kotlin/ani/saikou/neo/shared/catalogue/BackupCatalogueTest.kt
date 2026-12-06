package ani.saikou.neo.shared.catalogue

import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.network.http.HttpEngine
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SHA = "0123456789abcdef0123456789abcdef01234567"

class BackupCatalogueTest {
    private var now = 0L

    private fun TestScope.backup(engine: HttpEngine = backupEngine()) =
        BackupCatalogue(engine, StandardTestDispatcher(testScheduler)) { now }

    @Test
    fun readsTheLatestCommitSoTheDataIsFresh() =
        runTest {
            val engine = backupEngine()

            backup(engine).popular(page = 1, perPage = 5, showUnreleased = false)

            assertTrue(engine.urls.first().startsWith("https://api.github.com/repos/sanilili/media-index/commits/main"))
            assertEquals("https://cdn.jsdelivr.net/gh/sanilili/media-index@$SHA/data/index.json", engine.urls[1])
        }

    @Test
    fun withoutGitHubItReadsTheMainBranch() =
        runTest {
            val engine = backupEngine(gitHubDown = true)

            assertNotNull(backup(engine).popular(page = 1, perPage = 5, showUnreleased = false))

            assertTrue(engine.urls.any { it == "https://cdn.jsdelivr.net/gh/sanilili/media-index@main/data/index.json" })
        }

    @Test
    fun theCatalogueIsReadOnceWhileTheCommitHolds() =
        runTest {
            val engine = backupEngine()
            val backup = backup(engine)

            backup.popular(page = 1, perPage = 5, showUnreleased = false)
            backup.search("naruto", SearchFilter.ALL, page = 1, perPage = 5, showUnreleased = false)

            assertEquals(1, engine.urls.count { it.endsWith("/index.json") && "/anime/" !in it })
            assertEquals(1, engine.urls.count { "api.github.com" in it })
        }

    @Test
    fun anHourOnItAsksForTheLatestCommitAgain() =
        runTest {
            val engine = backupEngine()
            val backup = backup(engine)
            backup.popular(page = 1, perPage = 5, showUnreleased = false)

            now += 60 * 60 * 1_000 + 1
            backup.popular(page = 1, perPage = 5, showUnreleased = false)

            assertEquals(2, engine.urls.count { "api.github.com" in it })
        }

    @Test
    fun popularLeavesOutMusicAdultUnknownAndUnreleasedShows() =
        runTest {
            val page = assertNotNull(backup().popular(page = 1, perPage = 20, showUnreleased = false))

            assertEquals(listOf(21, 171018, 20, 40), page.items.map { it.id })
            assertFalse(page.hasNextPage)
        }

    @Test
    fun unreleasedShowsJoinWhenTheSettingSaysSo() =
        runTest {
            val page = assertNotNull(backup().popular(page = 1, perPage = 20, showUnreleased = true))

            assertTrue(32 in page.items.map { it.id })
        }

    @Test
    fun pagesSliceTheList() =
        runTest {
            val page = assertNotNull(backup().popular(page = 2, perPage = 2, showUnreleased = false))

            assertEquals(listOf(20, 40), page.items.map { it.id })
            assertFalse(page.hasNextPage)
        }

    @Test
    fun trendingIsWhatsAiringMostPopularFirst() =
        runTest {
            val page = assertNotNull(backup().trending(page = 1, perPage = 20, showUnreleased = false))

            assertEquals(listOf(21, 171018), page.items.map { it.id })
        }

    @Test
    fun aSeasonIsThatYearsShows() =
        runTest {
            val page = assertNotNull(backup().season(2026, page = 1, perPage = 20, showUnreleased = false))

            assertEquals(listOf(171018, 40), page.items.map { it.id })
        }

    @Test
    fun aGenreIsTheShowsWithIt() =
        runTest {
            val page = assertNotNull(backup().genre("Comedy", page = 1, perPage = 20, showUnreleased = false))

            assertEquals(listOf(171018), page.items.map { it.id })
        }

    @Test
    fun searchMatchesTitlesWhateverTheCase() =
        runTest {
            val page = assertNotNull(backup().search("dan da", SearchFilter.ALL, page = 1, perPage = 20, showUnreleased = false))

            assertEquals(listOf(171018), page.items.map { it.id })
        }

    @Test
    fun searchKeepsToTheFilter() =
        runTest {
            val page = assertNotNull(backup().search("a", SearchFilter.MOVIES, page = 1, perPage = 20, showUnreleased = false))

            assertEquals(listOf(40), page.items.map { it.id })
        }

    @Test
    fun aCardUsesTheLargeCover() =
        runTest {
            val card = assertNotNull(backup().popular(page = 1, perPage = 1, showUnreleased = false)).items.single()

            assertEquals("https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx21-a.jpg", card.coverImageUrl)
            assertEquals("ONE PIECE", card.title.english)
            assertEquals("TV", card.format)
        }

    @Test
    fun detailsReadTheShowsOwnFile() =
        runTest {
            val engine = backupEngine()

            val details = assertNotNull(backup(engine).details(171018))

            assertTrue(engine.urls.last().endsWith("@$SHA/data/anime/171/171018/index.json"))
            assertEquals(AnimeTitle(romaji = "Dandadan", english = "DAN DA DAN", native = "ダンダダン"), details.card.title)
            assertEquals(
                "https://s4.anilist.co/file/anilistcdn/media/anime/cover/large/bx171018-60q1B6GK2Ghb.jpg",
                details.card.coverImageUrl,
            )
            assertEquals(12, details.card.episodes)
            assertEquals(AnimeSeason.FALL, details.card.season)
            assertEquals(57334, details.malId)
            assertEquals(AirDate(2024, 10, 4), details.startDate)
            assertEquals(24, details.episodeMinutes)
            assertEquals("FINISHED", details.status)
            assertEquals("This is a story about Momo.<br><br>(Source: Crunchyroll)", details.description)
            assertEquals(listOf("Science SARU"), details.studios)
            // The manga it adapts isn't anime, so only the sequel is listed.
            assertEquals(listOf(Relation.SEQUEL), details.related.map { it.relation })
            assertEquals(listOf(21507), details.recommendations.map { it.id })
        }

    @Test
    fun aShowTheCopyDoesntHaveIsNull() =
        runTest {
            assertNull(backup().details(424242))
        }

    @Test
    fun rowsAskingAtOnceReadTheCatalogueOnce() =
        runTest {
            val engine = backupEngine()
            val backup = backup(engine)

            (1..4).map { async { backup.popular(page = it, perPage = 1, showUnreleased = false) } }.awaitAll()

            assertEquals(1, engine.urls.count { it.endsWith("/data/index.json") })
            assertEquals(1, engine.urls.count { "api.github.com" in it })
        }

    @Test
    fun withoutGitHubItWaitsAnHourBeforeAskingAgain() =
        runTest {
            val engine = backupEngine(gitHubDown = true)
            val backup = backup(engine)

            backup.details(171018)
            backup.details(171018)

            assertEquals(1, engine.urls.count { "api.github.com" in it })
        }

    @Test
    fun aFileForAnotherShowIsIgnored() =
        runTest {
            val engine =
                SiteEngineWithMisses { url ->
                    when {
                        "api.github.com" in url -> "commit"
                        url.endsWith("/anime/0/20/index.json") -> "details-171018"
                        else -> null
                    }
                }

            assertNull(backup(engine).details(20))
        }

    @Test
    fun itNeverAsksForAnythingButMetadata() =
        runTest {
            val engine = backupEngine()
            val backup = backup(engine)

            backup.popular(page = 1, perPage = 5, showUnreleased = false)
            backup.details(171018)

            assertTrue(engine.urls.all { it.startsWith("https://api.github.com/") || it.endsWith("/index.json") })
        }
}

/** Answers like GitHub and jsDelivr, from `resources/mediaindex`, and keeps the urls asked for. */
internal fun backupEngine(gitHubDown: Boolean = false): SiteEngineWithMisses =
    SiteEngineWithMisses { url ->
        when {
            "api.github.com" in url -> if (gitHubDown) null else "commit"
            url.endsWith("/anime/171/171018/index.json") -> "details-171018"
            url.endsWith("/data/index.json") -> "index"
            else -> null
        }
    }

/** Like [SiteEngine], but answers 404 where [fixture] gives null. */
internal class SiteEngineWithMisses(
    private val fixture: (url: String) -> String?,
) : HttpEngine {
    val urls = mutableListOf<String>()

    override suspend fun execute(request: HttpRequest): HttpResponse {
        urls += request.url
        val name = fixture(request.url) ?: return HttpResponse.Builder(404).body(okio.Buffer().writeUtf8("{}")).build()
        val body = checkNotNull(javaClass.getResource("/mediaindex/$name.json")) { "No fixture $name" }.readText()
        return HttpResponse
            .Builder(200)
            .body(okio.Buffer().writeUtf8(body))
            .build()
    }

    override fun close() {}
}
