package ani.saikou.neo.shared.details

import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.NextEpisode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EpisodeNewsTest {
    private val day = 86_400L
    private val now = 100 * day

    @Test
    fun anEpisodeOutThisWeekIsNewsWithTheOneAfterIt() {
        val next = NextEpisode(9, now + 5 * day)

        assertEquals(EpisodeNews.OutNow(8, next), show(next = next, airingAt = mapOf(8 to now - 2 * day)).episodeNews(now))
    }

    @Test
    fun anOlderEpisodeGivesWayToTheNextOne() {
        val next = NextEpisode(9, now + day)

        assertEquals(EpisodeNews.Airs(next), show(next = next, airingAt = mapOf(8 to now - 7 * day)).episodeNews(now))
        // AniList only lists the first 25, so a long show's last one isn't known.
        assertEquals(EpisodeNews.Airs(next), show(next = next).episodeNews(now))
    }

    @Test
    fun aNextEpisodeThatHasJustAiredIsOut() {
        assertEquals(EpisodeNews.OutNow(9, null), show(next = NextEpisode(9, now - 60)).episodeNews(now))
    }

    @Test
    fun aFinishedShowHasThemAllOut() {
        assertEquals(EpisodeNews.AllOut(12), show(status = "FINISHED").episodeNews(now))
        assertNull(show(status = "NOT_YET_RELEASED").episodeNews(now))
        assertNull(show(status = "FINISHED", count = null).episodeNews(now))
    }

    @Test
    fun aFilmHasNone() {
        assertNull(show(status = "FINISHED", format = "MOVIE").episodeNews(now))
    }

    @Test
    fun aSavedCopysScheduleIsLeftOut() {
        assertNull(show(next = NextEpisode(9, now - day)).copy(saved = true).episodeNews(now))
    }

    private fun show(
        status: String = "RELEASING",
        next: NextEpisode? = null,
        airingAt: Map<Int, Long> = emptyMap(),
        format: String = "TV",
        count: Int? = 12,
    ) = DetailsState.Loaded(
        AnimeDetails(
            card =
                AnimeCard(
                    id = 1,
                    title = AnimeTitle("Show", "Show", null),
                    coverImageUrl = null,
                    coverColor = null,
                    bannerImageUrl = null,
                    format = format,
                    episodes = count,
                    averageScore = null,
                    season = null,
                    seasonYear = null,
                ),
            description = null,
            status = status,
            episodeMinutes = null,
            genres = emptyList(),
            studios = emptyList(),
            nextEpisode = next,
            airingAt = airingAt,
        ),
    )
}
