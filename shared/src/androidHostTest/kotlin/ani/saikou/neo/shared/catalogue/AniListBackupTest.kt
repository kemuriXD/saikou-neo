package ani.saikou.neo.shared.catalogue

import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** #670: what the TV never loaded comes from the backup copy when AniList fails. */
class AniListBackupTest {
    private val backupSite = backupEngine()

    private fun TestScope.backup() = BackupCatalogue(backupSite, StandardTestDispatcher(testScheduler)) { 0 }

    @Test
    fun aShowNeverOpenedComesFromTheBackup() =
        runTest {
            val result = clientFor(OfflineEngine, saved = MemorySavedResponses(), backup = backup()).details(171018)

            val details = assertIs<AniListResult.Success<AnimeDetails>>(result)
            assertTrue(details.saved)
            assertEquals("DAN DA DAN", details.value.card.title.english)
        }

    @Test
    fun aRowWithNothingSavedComesFromTheBackup() =
        runTest {
            val result = clientFor(OfflineEngine, backup = backup()).popular()

            val page = assertIs<AniListResult.Success<AnimePage>>(result)
            assertTrue(page.saved)
            assertEquals(listOf(21, 171018, 20, 40), page.value.items.map { it.id })
        }

    // DAN DA DAN is a 2026 TV show in the backup.
    @Test
    fun theBackupNarrowsAGenreByYearAndFormat() =
        runTest {
            val client = clientFor(OfflineEngine, backup = backup())

            suspend fun ids(filter: GenreFilter) =
                assertIs<AniListResult.Success<AnimePage>>(client.genre("Comedy", filter = filter)).value.items.map { it.id }

            assertEquals(listOf(171018), ids(GenreFilter(year = 2026, format = ShowFormat.TV)))
            assertEquals(emptyList(), ids(GenreFilter(year = 2025)))
            assertEquals(emptyList(), ids(GenreFilter(format = ShowFormat.MOVIE)))
        }

    // The backup has no seasons, and a whole year in a season's place would be wrong.
    @Test
    fun theBackupCannotNarrowAGenreToASeason() =
        runTest {
            val client = clientFor(OfflineEngine, backup = backup())

            assertIs<AniListResult.Failure>(client.genre("Comedy", filter = GenreFilter(AnimeSeason.FALL, 2026)))
        }

    @Test
    fun theSavedCopyComesFirst() =
        runTest {
            val saved = MemorySavedResponses()
            val fresh = clientFor(RecordedEngine("browse-trending"), saved = saved).trending().success()

            val result = clientFor(OfflineEngine, saved = saved, backup = backup()).trending()

            assertEquals(fresh.items, assertIs<AniListResult.Success<AnimePage>>(result).value.items)
            assertTrue(backupSite.urls.isEmpty())
        }

    @Test
    fun searchFallsBackToTheBackup() =
        runTest {
            val result = clientFor(OfflineEngine, backup = backup()).search("naruto")

            assertEquals(listOf(20), assertIs<AniListResult.Success<AnimePage>>(result).value.items.map { it.id })
        }

    @Test
    fun cardsNeverSavedComeFromTheBackup() =
        runTest {
            val saved = MemorySavedResponses()
            clientFor(RecordedEngine("cards"), saved = saved).cards(listOf(1000)).success()

            val result = clientFor(OfflineEngine, saved = saved, backup = backup()).cards(listOf(1000, 171018))

            val cards = assertIs<AniListResult.Success<List<AiredCard>>>(result)
            assertTrue(cards.saved)
            assertEquals(setOf(1000, 171018), cards.value.map { it.card.id }.toSet())
        }

    @Test
    fun aCardComesFromTheBackup() =
        runTest {
            val card = clientFor(OfflineEngine, backup = backup()).card(171018)

            assertEquals("DAN DA DAN", card?.title?.english)
        }

    @Test
    fun theSeriesComeFromTheBackupInAniListsOrder() =
        runTest {
            val result = clientFor(OfflineEngine, backup = backup()).relatedSeries(171018)

            // The sequel comes before the other version, and the manga it adapts isn't a series of the show.
            val series = assertIs<AniListResult.Success<List<Int>>>(result)
            assertTrue(series.saved)
            assertEquals(listOf(185660, 191000), series.value)
        }

    @Test
    fun offlineNeverAsksTheBackup() =
        runTest {
            val result = clientFor(RecordedEngine("details"), isOnline = { false }, backup = backup()).details(171018)

            assertIs<AniListResult.Failure>(result)
            assertTrue(backupSite.urls.isEmpty())
        }

    @Test
    fun withoutTheBackupEitherItStillFails() =
        runTest {
            assertIs<AniListResult.Failure>(clientFor(OfflineEngine, backup = backup()).details(424242))
        }
}
