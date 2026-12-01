package ani.saikou.neo.shared.schedule

import ani.saikou.neo.shared.catalogue.AirType
import ani.saikou.neo.shared.catalogue.AiringEpisode
import ani.saikou.neo.shared.catalogue.AnimeTitle
import ani.saikou.neo.shared.catalogue.TimetableEpisode
import kotlin.test.Test
import kotlin.test.assertEquals

internal fun airing(
    id: Int,
    english: String?,
    romaji: String? = english,
    synonyms: List<String> = emptyList(),
    episode: Int = 1,
) = AiringEpisode(id, AnimeTitle(romaji = romaji, english = english, native = null), synonyms, episode)

class ScheduleTitlesTest {
    private val onePiece = airing(21, english = "ONE PIECE", synonyms = listOf("OP"), episode = 1150)
    private val chitose =
        airing(
            198727,
            english = "Chitose Is in the Ramune Bottle 2nd Cour",
            romaji = "Chitose-kun wa Ramune Bin no Naka Part 2",
            synonyms = listOf("Chiramune", "Chitose Is in the Ramune Bottle Part 2"),
            episode = 7,
        )

    private fun titles(
        episodes: List<TimetableEpisode>,
        airing: List<AiringEpisode>,
        saved: Map<String, Int> = emptyMap(),
    ) = aniListTitles(episodes, airing) { saved[it] }

    @Test
    fun aTitleMatchTakesAniListsTitleAndCasing() {
        val week =
            listOf(
                episode("one-piece", 1150, AirType.SUB, "2026-11-18T01:00:00Z", title = "One Piece", english = "One Piece"),
                episode("chitose", 7, AirType.SUB, "2026-11-18T02:00:00Z", english = "Chitose Is in the Ramune Bottle Part 2"),
            )

        val titles = titles(week, listOf(onePiece, chitose))

        assertEquals(onePiece.title, titles["one-piece"])
        assertEquals(chitose.title, titles["chitose"])
    }

    @Test
    fun punctuationAndSpacesDontStopAMatch() {
        val frieren = airing(154587, english = "Frieren: Beyond Journey's End")
        val week = listOf(episode("frieren", 5, AirType.SUB, "2026-11-18T01:00:00Z", english = "Frieren - Beyond Journeys End"))

        assertEquals(frieren.title, titles(week, listOf(frieren))["frieren"])
    }

    @Test
    fun aSavedMatchWinsOverTheTitle() {
        val other = airing(9, english = "Psyren Special")
        val week = listOf(episode("psyren", 2, AirType.SUB, "2026-11-18T01:00:00Z"))

        val titles = titles(week, listOf(airing(10, english = "Psyren"), other), saved = mapOf("psyren" to 9))

        assertEquals(other.title, titles["psyren"])
    }

    @Test
    fun aSavedMatchThatIsntAiringKeepsTheTimetableTitle() {
        val week = listOf(episode("psyren", 2, AirType.SUB, "2026-11-18T01:00:00Z"))

        assertEquals(emptyMap(), titles(week, listOf(airing(10, english = "Psyren")), saved = mapOf("psyren" to 9)))
    }

    @Test
    fun aTitleSeveralShowsShareIsNoMatch() {
        val week = listOf(episode("chiramune", 3, AirType.SUB, "2026-11-18T01:00:00Z", title = "Chiramune"))
        val first = airing(180082, english = "Chitose Is in the Ramune Bottle", synonyms = listOf("Chiramune"), episode = 1)

        assertEquals(emptyMap(), titles(week, listOf(first, chitose)))
    }

    @Test
    fun theEpisodeNumberSettlesASharedTitle() {
        val week = listOf(episode("chiramune", 7, AirType.SUB, "2026-11-18T01:00:00Z", title = "Chiramune"))
        val first = airing(180082, english = "Chitose Is in the Ramune Bottle", synonyms = listOf("Chiramune"), episode = 1)

        assertEquals(chitose.title, titles(week, listOf(first, chitose))["chiramune"])
    }

    @Test
    fun aNameOnlyOneShowHasWinsOverOneTheyShare() {
        val week =
            listOf(
                episode(
                    "chitose",
                    3,
                    AirType.SUB,
                    "2026-11-18T01:00:00Z",
                    title = "Chiramune",
                    english = "Chitose Is in the Ramune Bottle Part 2",
                ),
            )
        val first = airing(180082, english = "Chitose Is in the Ramune Bottle", synonyms = listOf("Chiramune"), episode = 1)

        assertEquals(chitose.title, titles(week, listOf(first, chitose))["chitose"])
    }

    @Test
    fun aShowAniListDoesntHaveKeepsTheTimetableTitle() {
        val week = listOf(episode("psyren", 2, AirType.SUB, "2026-11-18T01:00:00Z"))

        assertEquals(emptyMap(), titles(week, listOf(onePiece)))
    }
}
