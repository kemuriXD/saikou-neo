package ani.saikou.neo.shared.details

import ani.saikou.neo.shared.catalogue.AirDate
import ani.saikou.neo.shared.catalogue.AnimeCard
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.ChiakiEntry
import ani.saikou.neo.shared.catalogue.ChiakiKind
import ani.saikou.neo.shared.catalogue.Relation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChiakiStepsTest {
    private fun entry(
        malId: Int,
        aniListId: Int? = malId,
        kind: ChiakiKind = ChiakiKind.Main,
        format: String? = "TV",
        related: Map<Int, String> = emptyMap(),
    ) = ChiakiEntry(malId, aniListId, "Entry $malId", format, 12, 24, AirDate(2010, 1, 1), kind, related = related)

    private fun card(id: Int) = AnimeCard(id, AnimeTitle("AniList $id", null, null), "cover-$id", null, null, "TV", 12, null, null, 2010)

    @Test
    fun stepsFollowChiakisOrderWithAniListsCards() {
        val steps =
            chiakiSteps(
                listOf(entry(1), entry(2), entry(3)),
                mapOf(1 to card(1), 2 to card(2), 3 to card(3)),
                animeId = 2,
                malId = 2,
            )!!

        assertEquals(listOf(card(1), card(2), card(3)), steps.map { it.card })
        assertEquals(listOf(false, true, false), steps.map { it.here })
    }

    @Test
    fun extrasAreLeftOut() {
        val steps = chiakiSteps(listOf(entry(1), entry(2, kind = ChiakiKind.Extra), entry(3)), mapOf(1 to card(1), 3 to card(3)), 1, 1)!!

        assertEquals(listOf(1, 3), steps.map { it.card.id })
    }

    @Test
    fun optionalEntriesSaySo() {
        val steps = chiakiSteps(listOf(entry(1), entry(2, kind = ChiakiKind.Optional)), mapOf(1 to card(1), 2 to card(2)), 1, 1)!!

        assertEquals(listOf(false, true), steps.map { it.optional })
    }

    @Test
    fun anEntryAniListDoesNotHaveShowsChiakisTitleAndMalsCoverAndCannotOpen() {
        val steps =
            chiakiSteps(
                listOf(entry(1), entry(2, aniListId = null, format = "TV Special")),
                mapOf(1 to card(1)),
                1,
                1,
                covers = mapOf(2 to "mal-2"),
            )!!

        val recap = steps[1]
        assertFalse(recap.openable)
        assertEquals("Entry 2", recap.card.title.romaji)
        assertEquals("mal-2", recap.card.coverImageUrl)
        assertEquals("SPECIAL", recap.card.format)
        assertEquals(2010, recap.card.seasonYear)
        assertTrue(steps[0].openable)
    }

    @Test
    fun anEntryAniListCouldNotFindCannotOpen() {
        val steps = chiakiSteps(listOf(entry(1), entry(2)), mapOf(1 to card(1)), 1, 1)!!

        assertFalse(steps[1].openable)
    }

    @Test
    fun thisShowIsFoundByItsMalIdWhenChiakiHasNoAniListId() {
        val steps = chiakiSteps(listOf(entry(1, aniListId = null), entry(2)), mapOf(2 to card(2)), animeId = 99, malId = 1)!!

        assertTrue(steps[0].here)
        assertFalse(steps[0].openable)
    }

    @Test
    fun thisShowKeepsItsAniListTitleWhenChiakiHasNoAniListIdForIt() {
        val here = AnimeCard(99, AnimeTitle("Romaji 99", "English 99", null), "cover-99", null, null, "TV", 12, null, null, 2010)
        val steps = chiakiSteps(listOf(entry(1, aniListId = null), entry(2)), mapOf(2 to card(2), 99 to here), animeId = 99, malId = 1)!!

        assertTrue(steps[0].here)
        assertEquals(here, steps[0].card)
    }

    @Test
    fun eachEntrySaysHowItIsRelatedToThisShow() {
        // This show names its prequel, its sequel and a recap. A later film names this show as its prequel.
        val here = entry(2, related = mapOf(1 to "Prequel", 3 to "Sequel", 5 to "Summary"))
        val film = entry(4, related = mapOf(2 to "Prequel"))
        val steps =
            chiakiSteps(
                listOf(entry(1), here, entry(3), film, entry(5, aniListId = null), entry(6)),
                (1..6).associateWith(::card),
                animeId = 2,
                malId = 2,
            )!!

        assertEquals(listOf(Relation.PREQUEL, null, Relation.SEQUEL, Relation.SEQUEL, null, null), steps.map { it.relation })
    }

    @Test
    fun aListWithNothingButThisShowIsNoList() {
        assertNull(chiakiSteps(listOf(entry(1), entry(2, kind = ChiakiKind.Extra)), mapOf(1 to card(1)), 1, 1))
    }
}
