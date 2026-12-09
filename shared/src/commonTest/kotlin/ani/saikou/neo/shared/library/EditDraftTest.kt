package ani.saikou.neo.shared.library

import ani.saikou.neo.shared.account.ListStatus
import ani.saikou.neo.shared.catalogue.AnimeTitle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditDraftTest {
    private val show =
        LibraryShow(
            id = 7,
            title = AnimeTitle(null, "Show", null),
            coverImageUrl = null,
            status = ListStatus.WATCHING,
            progress = 9,
            score = 8.0,
            episodes = 12,
            airing = false,
            nextEpisode = null,
            nextAiringAt = null,
            updatedAt = null,
        )
    private val draft = EditDraft(show, ScoreFormat.POINT_10)

    private class Recording(
        val refuse: String? = null,
    ) : EntryEdits {
        val calls = mutableListOf<String>()

        private fun call(
            name: String,
            vararg args: Any,
        ): Boolean {
            calls += "$name ${args.joinToString(" ")}"
            return name != refuse
        }

        override suspend fun changeStatus(
            animeId: Int,
            to: ListStatus,
            forUser: Int,
        ) = call("status", animeId, to, forUser)

        override suspend fun changeProgress(
            animeId: Int,
            to: Int,
            forUser: Int,
        ) = call("progress", animeId, to, forUser)

        override suspend fun changeScore(
            animeId: Int,
            score: Int,
            forUser: Int,
        ) = call("score", animeId, score, forUser)

        override suspend fun remove(
            animeId: Int,
            forUser: Int,
        ) = call("remove", animeId, forUser)
    }

    @Test
    fun `a new draft is the entry as it was`() {
        assertFalse(draft.changed)
        assertFalse(draft.reachesMyAnimeList)
    }

    @Test
    fun `score and progress step and stop at their ends`() {
        assertEquals(9.0, draft.scoreMoved(1).score)
        assertEquals(10.0, draft.scoreMoved(5).score)
        assertEquals(0.0, draft.scoreMoved(-20).score)
        assertEquals(10, draft.progressMoved(1).progress)
        assertEquals(12, draft.progressMoved(30).progress)
        assertEquals(0, draft.progressMoved(-30).progress)
    }

    @Test
    fun `progress has no top where the total isn't known`() {
        val open = draft.copy(show = show.copy(episodes = null))

        assertEquals(109, open.progressMoved(100).progress)
    }

    @Test
    fun `status goes round the lists in their order`() {
        assertEquals(ListStatus.PLANNING, draft.statusMoved(1).status)
        assertEquals(ListStatus.DROPPED, draft.statusMoved(-1).status)
        assertEquals(ListStatus.WATCHING, draft.statusMoved(5).status)
        assertTrue(draft.statusMoved(1).statusChanged)
        assertFalse(draft.statusMoved(5).statusChanged)
    }

    @Test
    fun `going round back to Watching keeps a rewatch`() {
        val rewatching = EditDraft(show.copy(status = ListStatus.REWATCHING), ScoreFormat.POINT_10)

        assertEquals(ListStatus.PLANNING, rewatching.statusMoved(1).status)
        assertEquals(ListStatus.REWATCHING, rewatching.statusMoved(1).statusMoved(-1).status)
        assertEquals(ListStatus.REWATCHING, rewatching.statusMoved(5).status)
        assertFalse(rewatching.statusMoved(1).statusMoved(-1).statusChanged)
    }

    @Test
    fun `only a status or progress change reaches MyAnimeList`() {
        assertFalse(draft.scoreMoved(1).reachesMyAnimeList)
        assertTrue(draft.scoreMoved(1).progressMoved(1).reachesMyAnimeList)
        assertTrue(draft.statusMoved(1).reachesMyAnimeList)
    }

    @Test
    fun `saving sends only what changed, status first and score last`() =
        runTest {
            val edits = Recording()

            assertTrue(
                draft
                    .scoreMoved(2)
                    .progressMoved(-3)
                    .statusMoved(2)
                    .save(edits, userId = 1),
            )

            // The score goes out of 100.
            assertEquals(listOf("status 7 COMPLETED 1", "progress 7 6 1", "score 7 100 1"), edits.calls)
        }

    @Test
    fun `saving nothing sends nothing`() =
        runTest {
            val edits = Recording()

            assertTrue(draft.save(edits, userId = 1))
            assertTrue(edits.calls.isEmpty())
        }

    @Test
    fun `saving stops at the first change AniList refuses`() =
        runTest {
            val edits = Recording(refuse = "progress")

            assertFalse(draft.scoreMoved(1).progressMoved(1).save(edits, userId = 1))
            assertEquals(listOf("progress 7 10 1"), edits.calls)
        }
}
