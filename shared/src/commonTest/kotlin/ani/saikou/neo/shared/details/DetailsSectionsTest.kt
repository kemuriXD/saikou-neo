package ani.saikou.neo.shared.details

import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeDetails
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.NextEpisode
import ani.saikou.neo.shared.catalogue.RelatedAnime
import ani.saikou.neo.shared.catalogue.Relation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DetailsSectionsTest {
    @Test
    fun overviewComesFirst() {
        assertEquals(DetailsSection.OVERVIEW, DetailsState.Loaded(details()).sections.first())
    }

    // A watch order belongs to a franchise, so a show on its own has no tab for one.
    @Test
    fun watchOrderHasATabOnlyForAFranchise() {
        val sequel = RelatedAnime(details().card.copy(id = 2), Relation.SEQUEL)

        assertTrue(DetailsSection.WATCH_ORDER in DetailsState.Loaded(details().copy(related = listOf(sequel))).sections)
        assertFalse(DetailsSection.WATCH_ORDER in DetailsState.Loaded(details()).sections)
    }

    @Test
    fun recommendationsHaveATabOnlyWhenThereAreSome() {
        val recommended = details().card.copy(id = 3)

        assertEquals(
            DetailsSection.RECOMMENDATIONS,
            DetailsState.Loaded(details().copy(recommendations = listOf(recommended))).sections.last(),
        )
        assertFalse(DetailsSection.RECOMMENDATIONS in DetailsState.Loaded(details()).sections)
    }

    private fun details() =
        AnimeDetails(
            card = AnimeCard(1, AnimeTitle("Show", null, null), null, null, null, "TV", 12, null, null, null),
            description = null,
            status = null,
            episodeMinutes = null,
            genres = emptyList(),
            studios = emptyList(),
            nextEpisode = null,
        )

    @Test
    fun theTimeLeftIsInWholeMinutesAndNeverNoneBeforeItAirs() {
        assertEquals(TimeLeft(0, 4, 40), timeLeft(at = 4 * 3600 + 39 * 60 + 30, now = 0))
        assertEquals(TimeLeft(3, 2, 0), timeLeft(at = 3 * 86_400 + 2 * 3600, now = 0))
        assertEquals(TimeLeft(0, 0, 1), timeLeft(at = 10, now = 0))
        assertEquals(TimeLeft(0, 0, 0), timeLeft(at = 0, now = 10))
    }

    // A show that's airing counts down to its next episode elsewhere, and a saved one's date may have passed.
    @Test
    fun onlyAShowThatHasntStartedHasAPremiere() {
        val first = NextEpisode(1, 1_000)
        val coming = details().copy(status = "NOT_YET_RELEASED", nextEpisode = first)

        assertEquals(first, DetailsState.Loaded(coming).premiere)
        assertEquals(null, DetailsState.Loaded(coming, saved = true).premiere)
        assertEquals(null, DetailsState.Loaded(coming.copy(status = "RELEASING")).premiere)
        assertEquals(null, DetailsState.Loaded(coming.copy(nextEpisode = NextEpisode(2, 1_000))).premiere)
    }

    // AniList can say how many episodes a show will have before it has a date for the first.
    @Test
    fun aShowIsntOutUntilItsFirstEpisodeIs() {
        val coming = details().copy(status = "NOT_YET_RELEASED")

        assertTrue(DetailsState.Loaded(coming).notOut)
        assertTrue(DetailsState.Loaded(coming.copy(nextEpisode = NextEpisode(1, 1_000))).notOut)
        assertFalse(DetailsState.Loaded(coming.copy(nextEpisode = NextEpisode(2, 1_000))).notOut)
        assertFalse(DetailsState.Loaded(coming, saved = true).notOut)
        assertFalse(DetailsState.Loaded(details().copy(status = "RELEASING")).notOut)
    }
}
