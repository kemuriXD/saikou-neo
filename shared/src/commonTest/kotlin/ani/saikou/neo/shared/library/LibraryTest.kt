package ani.saikou.neo.shared.library

import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.catalogue.AnimeTitle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryTest {
    private val profile = LibraryProfile(1, "Kemuri", null, null, ScoreFormat.POINT_10, episodesWatched = 0, minutesWatched = 0)

    private fun show(
        id: Int,
        title: String,
        status: ListStatus = ListStatus.WATCHING,
        progress: Int = 0,
        score: Double = 0.0,
        updatedAt: Long? = null,
        airing: Boolean = false,
        nextEpisode: Int? = null,
    ) = LibraryShow(
        id = id,
        title = AnimeTitle(romaji = null, english = title, native = null),
        coverImageUrl = null,
        status = status,
        progress = progress,
        score = score,
        episodes = 12,
        airing = airing,
        nextEpisode = nextEpisode,
        nextAiringAt = null,
        updatedAt = updatedAt,
    )

    private val shows =
        listOf(
            show(1, "beta", progress = 3, score = 7.0, updatedAt = 300),
            show(2, "Alpha", progress = 9, score = 9.0, updatedAt = 100, airing = true, nextEpisode = 11),
            show(3, "Gamma", progress = 1, score = 7.0, updatedAt = null, airing = true, nextEpisode = 2),
            show(4, "Delta", status = ListStatus.REWATCHING, progress = 5, updatedAt = 200),
            show(5, "Epsilon", status = ListStatus.PLANNING),
            show(6, "Zeta", status = ListStatus.COMPLETED, progress = 12),
            show(7, "Eta", status = ListStatus.PAUSED),
            show(8, "Theta", status = ListStatus.DROPPED),
        )
    private val library = Library(profile, shows)

    private fun ids(choice: LibraryChoice) = library.shown(choice).map { it.id }

    @Test
    fun rewatchingShowsAreOnWatching() {
        assertEquals(ListStatus.REWATCHING, shows[3].status)
        assertEquals(LibraryList.WATCHING, shows[3].list)
    }

    @Test
    fun eachListIsCounted() {
        assertEquals(
            mapOf(
                LibraryList.WATCHING to 4,
                LibraryList.PLANNING to 1,
                LibraryList.COMPLETED to 1,
                LibraryList.PAUSED to 1,
                LibraryList.DROPPED to 1,
            ),
            library.counts,
        )
    }

    @Test
    fun lastWatchedIsNewestFirstWithUnknownTimesLast() {
        assertEquals(listOf(1, 4, 2, 3), ids(LibraryChoice(sort = LibrarySort.LAST_WATCHED)))
    }

    @Test
    fun titleIsAToZIgnoringCase() {
        assertEquals(listOf(2, 1, 4, 3), ids(LibraryChoice(sort = LibrarySort.TITLE)))
    }

    @Test
    fun scoreIsHighestFirstAndTiesGoByTitle() {
        assertEquals(listOf(2, 1, 3, 4), ids(LibraryChoice(sort = LibrarySort.SCORE)))
    }

    @Test
    fun progressIsMostWatchedFirst() {
        assertEquals(listOf(2, 4, 1, 3), ids(LibraryChoice(sort = LibrarySort.PROGRESS)))
    }

    @Test
    fun airingKeepsShowsStillComingOut() {
        assertEquals(listOf(2, 3), ids(LibraryChoice(filter = LibraryFilter.AIRING, sort = LibrarySort.TITLE)))
    }

    @Test
    fun newEpisodeKeepsShowsWithAnAiredEpisodeNotWatched() {
        assertTrue(shows[1].newEpisode)
        assertFalse(shows[2].newEpisode)
        assertEquals(listOf(2), ids(LibraryChoice(filter = LibraryFilter.NEW_EPISODE)))
    }

    @Test
    fun anotherListShowsOnlyItsShows() {
        assertEquals(listOf(5), ids(LibraryChoice(list = LibraryList.PLANNING)))
        assertEquals(listOf(6), ids(LibraryChoice(list = LibraryList.COMPLETED)))
    }

    @Test
    fun anEmptyLibraryHasNoShowsAndZeroCounts() {
        val empty = Library(profile, emptyList())

        assertEquals(emptyList(), empty.shown(LibraryChoice()))
        assertEquals(LibraryList.entries.associateWith { 0 }, empty.counts)
    }

    @Test
    fun `a score moves by the step of its format and stays in range`() {
        assertEquals(8.0, ScoreFormat.POINT_10.moved(7.0, 1))
        assertEquals(0.0, ScoreFormat.POINT_10.moved(0.0, -1))
        assertEquals(10.0, ScoreFormat.POINT_10.moved(10.0, 1))
        assertEquals(7.6, ScoreFormat.POINT_10_DECIMAL.moved(7.5, 1))
        assertEquals(3.0, ScoreFormat.POINT_3.moved(3.0, 1))
        assertEquals(100.0, ScoreFormat.POINT_100.moved(99.0, 5))
    }

    @Test
    fun `a score is saved out of 100 whatever format it is in`() {
        assertEquals(85, ScoreFormat.POINT_100.toRaw(85.0))
        assertEquals(75, ScoreFormat.POINT_10_DECIMAL.toRaw(7.5))
        assertEquals(80, ScoreFormat.POINT_10.toRaw(8.0))
        assertEquals(80, ScoreFormat.POINT_5.toRaw(4.0))
        assertEquals(35, ScoreFormat.POINT_3.toRaw(1.0))
        assertEquals(84, ScoreFormat.POINT_3.toRaw(3.0))
        assertEquals(0, ScoreFormat.POINT_10.toRaw(0.0))
    }

    @Test
    fun `episodes left count down to the last episode`() {
        assertEquals(3, show(1, "a", progress = 9).episodesLeft)
        assertEquals(null, show(1, "a", progress = 12).episodesLeft)
        assertEquals(
            null,
            LibraryShow(1, AnimeTitle(null, "a", null), null, ListStatus.WATCHING, 2, 0.0, null, true, null, null, null).episodesLeft,
        )
    }

    @Test
    fun `a score reads the way the user set it`() {
        assertEquals("85", ScoreFormat.POINT_100.show(85.0))
        assertEquals("7.5", ScoreFormat.POINT_10_DECIMAL.show(7.5))
        assertEquals("8.0", ScoreFormat.POINT_10_DECIMAL.show(8.0))
        assertEquals("8", ScoreFormat.POINT_10.show(8.0))
        assertEquals("4", ScoreFormat.POINT_5.show(4.0))
        assertEquals("2", ScoreFormat.POINT_3.show(2.0))
        assertEquals(null, ScoreFormat.POINT_10.show(0.0))
    }

    @Test
    fun `days watched come from minutes`() {
        assertEquals(21, profile.copy(minutesWatched = 21 * 1440 + 700).daysWatched)
        assertEquals(0, profile.daysWatched)
    }

    // AniList keeps each score out of 100, and shows it back as it was given.
    @Test
    fun aRawScoreComesBackInTheUsersFormat() {
        for (format in ScoreFormat.entries) {
            for (score in listOf(0.0, 1.0, 2.0, 3.0)) assertEquals(score, format.fromRaw(format.toRaw(score)), "$score in $format")
        }
        assertEquals(8.5, ScoreFormat.POINT_10_DECIMAL.fromRaw(85))
        assertEquals(87.0, ScoreFormat.POINT_100.fromRaw(87))
    }

    // One given in another format goes to the nearest, but never to no score.
    @Test
    fun aScoreBetweenTwoGoesToTheNearest() {
        assertEquals(4.0, ScoreFormat.POINT_5.fromRaw(75))
        assertEquals(1.0, ScoreFormat.POINT_5.fromRaw(3))
        assertEquals(1.0, ScoreFormat.POINT_3.fromRaw(10))
    }
}
